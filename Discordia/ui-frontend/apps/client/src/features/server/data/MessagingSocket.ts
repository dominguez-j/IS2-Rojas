import {Endpoints} from '@discordia/api-client';
import {getApiBaseUrl} from '@discordia/config';
import {
  parseAttachmentReservation,
  parseMessageAttachment,
  parsePresenceStatuses,
  type AttachmentReservation,
  type AttachmentSendAttempt,
  type AttachmentSendResult,
  type AttachmentTarget,
  type AttachmentUploadStatus,
  type MessageAttachment,
  type PresenceStatus,
} from '@discordia/contracts';
import * as Crypto from 'expo-crypto';

import type {MessageMention} from '../model/ServerModel';

/**
 * Cliente del WebSocket de mensajería del gateway. Mantiene una conexión por
 * sesión, se suscribe a los canales que la pantalla está mirando y reconecta
 * con backoff. Al reconectar reenvía `subscribe` con el último `seq` visto
 * (`afterSeq`), así el servidor recupera lo perdido por delta.
 *
 * De los canales que el usuario ve pero no tiene abiertos llega solo
 * `channel.activity`, para los indicadores de no leídos (`onActivity`).
 */

/** Mensaje tal como lo emite el protocolo WebSocket de messaging-service. */
export type ServerMessage = {
  id: string;
  seq: number;
  /** Cursor de cambios: avanza en altas, ediciones y borrados sin mover `seq`. */
  changeSeq?: number;
  channelId?: string;
  conversationId?: string;
  author: string;
  content: string;
  createdAt: string;
  editedAt: string | null;
  mentions?: MessageMention[];
  reactions?: ServerReaction[];
  attachment?: MessageAttachment;
};

export type ServerReaction = {
  emoji: string;
  usernames: string[];
};

/** Mensaje nuevo en un canal que el usuario ve pero no tiene suscrito. */
export type ChannelActivityEvent = {
  channelId: string;
  serverId: string;
  seq: number;
};

/** Mención dirigida al usuario, aunque no tenga el canal abierto. */
export type ChannelMentionEvent = {
  channelId: string;
  serverId: string;
  message: ServerMessage;
};

export type MessagingSocketEvent =
  | {type: 'created'; message: ServerMessage}
  | {type: 'updated'; message: ServerMessage}
  | {type: 'deleted'; messageId: string; seq: number}
  | {type: 'reaction'; messageId: string; reaction: ServerReaction}
  | {type: 'resync_required'};

/** Evento de un DM: alta/edición con el mensaje o tombstone de borrado. */
export type DirectMessageEvent =
  | {type: 'created' | 'updated'; message: ServerMessage}
  | {type: 'deleted'; messageId: string; conversationId: string; seq: number};

/**
 * Error de un frame `error` del servidor. Conserva el `code` del protocolo para
 * que la capa de datos pueda traducirlo a un error de dominio.
 */
export class MessagingSocketError extends Error {
  constructor(
    message: string,
    readonly code: string | null,
  ) {
    super(message);
    this.name = 'MessagingSocketError';
  }
}

/** Subconjunto de `WebSocket` que usa el cliente; inyectable en tests. */
export type WebSocketLike = {
  send(data: string): void;
  close(code?: number, reason?: string): void;
  onopen: (() => void) | null;
  onmessage: ((event: {data: unknown}) => void) | null;
  onclose: ((event: {code: number}) => void) | null;
  onerror: ((event: unknown) => void) | null;
};

export type MessagingSocketOptions = {
  getAccessToken: () => string | null;
  /** Renueva la sesión; se llama cuando el servidor cierra con 4401. */
  refreshSession: () => Promise<void>;
  /** URL del gateway; por defecto se deriva de `EXPO_PUBLIC_API_URL`. */
  baseUrl?: string;
  createSocket?: (url: string) => WebSocketLike;
  createNonce?: () => string;
  /** Espera máxima del `ack` de un envío. */
  sendTimeoutMs?: number;
  /** Retardo de reconexión por intento; inyectable para tests. */
  reconnectDelayMs?: (attempt: number) => number;
};

type SendFrame = {content: string} & (
  | {type: 'message.send'; channelId: string}
  | {type: 'dm.send'; recipientUsername: string}
);

type PendingRequest = {
  responseType:
    'attachment.prepared' | 'attachment.status' | 'presence.statuses';
  accept: (frame: Record<string, unknown>) => void;
  reject: (error: Error) => void;
  timer: ReturnType<typeof setTimeout>;
};

type PendingSend = {
  resolve: (message: ServerMessage) => void;
  reject: (error: Error) => void;
  channelId?: string;
  attachmentUploadId?: string;
  content: string;
  timer: ReturnType<typeof setTimeout>;
};

/** Edición o borrado en vuelo: solo espera el `ack` (o el `error`) de su nonce. */
type PendingAction = {
  resolve: () => void;
  reject: (error: Error) => void;
  timer: ReturnType<typeof setTimeout>;
};

const TOKEN_EXPIRED_CLOSE_CODE = 4401;
const DEFAULT_SEND_TIMEOUT_MS = 10_000;
const MAX_RECENT_MESSAGES = 50;

export function toWebSocketUrl(baseUrl: string, accessToken: string): string {
  const wsBase = baseUrl.replace(/^http/, 'ws').replace(/\/+$/, '');
  return `${wsBase}${Endpoints.messaging.websocket}?access_token=${encodeURIComponent(accessToken)}`;
}

export class MessagingSocket {
  private readonly getAccessToken: () => string | null;
  private readonly refreshSession: () => Promise<void>;
  private readonly baseUrl: string;
  private readonly createSocket: (url: string) => WebSocketLike;
  private readonly createNonce: () => string;
  private readonly sendTimeoutMs: number;
  private readonly reconnectDelayMs: (attempt: number) => number;

  private socket: WebSocketLike | null = null;
  private ready = false;
  private hasConnected = false;
  private closedByUser = false;
  private reconnectAttempt = 0;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly handlers = new Map<
    string,
    Set<{handler: (event: MessagingSocketEvent) => void}>
  >();
  private readonly activityHandlers = new Set<
    (event: ChannelActivityEvent) => void
  >();
  private readonly mentionHandlers = new Set<
    (event: ChannelMentionEvent) => void
  >();
  private readonly directMessageHandlers = new Set<
    (event: DirectMessageEvent) => void
  >();
  private readonly reconnectHandlers = new Set<() => void>();
  private readonly lastSeqByChannel = new Map<string, number>();
  private readonly lastChangeSeqByChannel = new Map<string, number>();
  private readonly pendingSends = new Map<string, PendingSend>();
  private readonly pendingRequests = new Map<string, PendingRequest>();
  private readonly attachmentAttempts = new Set<string>();
  private readonly pendingActions = new Map<string, PendingAction>();
  private readonly recentMessages = new Map<string, ServerMessage>();

  constructor(options: MessagingSocketOptions) {
    this.getAccessToken = options.getAccessToken;
    this.refreshSession = options.refreshSession;
    this.baseUrl = options.baseUrl ?? getApiBaseUrl();
    this.createSocket =
      options.createSocket ??
      (url => new WebSocket(url) as unknown as WebSocketLike);
    this.createNonce = options.createNonce ?? (() => Crypto.randomUUID());
    this.sendTimeoutMs = options.sendTimeoutMs ?? DEFAULT_SEND_TIMEOUT_MS;
    this.reconnectDelayMs =
      options.reconnectDelayMs ??
      (attempt => Math.min(1000 * 2 ** attempt, 30_000));
  }

  /**
   * Sigue los eventos del canal. `afterSeq` recupera las altas y `afterChangeSeq`
   * las ediciones/borrados de mensajes que ya existían antes del cursor.
   */
  subscribe(
    channelId: string,
    handler: (event: MessagingSocketEvent) => void,
    afterSeq?: number,
    afterChangeSeq?: number,
  ): () => void {
    if (this.closedByUser) return () => undefined;
    let listeners = this.handlers.get(channelId);
    const first = !listeners;
    if (!listeners) {
      listeners = new Set();
      this.handlers.set(channelId, listeners);
    }
    // Cada alta tiene identidad propia, incluso si dos vistas usan el mismo callback.
    const listener = {handler};
    listeners.add(listener);
    if (afterSeq !== undefined) this.advanceLastSeq(channelId, afterSeq);
    if (afterChangeSeq !== undefined)
      this.advanceLastChangeSeq(channelId, afterChangeSeq);
    if (this.ready && first) this.sendSubscribe(channelId);
    this.ensureConnected();

    return () => {
      if (
        this.handlers.get(channelId) !== listeners ||
        !listeners.delete(listener)
      )
        return;
      if (listeners.size > 0) return;
      this.handlers.delete(channelId);
      this.lastSeqByChannel.delete(channelId);
      this.lastChangeSeqByChannel.delete(channelId);
      if (this.ready) this.send({type: 'unsubscribe', channelId});
    };
  }

  /**
   * Escucha la actividad de los canales no suscritos. Por sí sola mantiene la
   * conexión abierta (y la reconecta), aunque no haya ningún canal abierto.
   */
  onActivity(handler: (event: ChannelActivityEvent) => void): () => void {
    this.activityHandlers.add(handler);
    this.ensureConnected();
    return () => {
      this.activityHandlers.delete(handler);
    };
  }

  /** Recibe las menciones dirigidas al usuario aunque no tenga el canal abierto. */
  onMention(handler: (event: ChannelMentionEvent) => void): () => void {
    this.mentionHandlers.add(handler);
    this.ensureConnected();
    return () => {
      this.mentionHandlers.delete(handler);
    };
  }

  /**
   * Pide al servidor que recargue los canales observados: la lista se resuelve
   * al conectar, así que hace falta al entrar a un servidor o ver un canal nuevo.
   */
  refreshWatchedChannels(): void {
    if (this.ready) {
      this.send({type: 'watch.refresh'});
    }
  }

  /**
   * Recibe todos los eventos de DMs mientras la conexión esté abierta. El
   * servidor los entrega a ambos participantes aunque no tengan la conversación
   * abierta.
   */
  onDirectMessage(handler: (event: DirectMessageEvent) => void): () => void {
    this.directMessageHandlers.add(handler);
    this.ensureConnected();
    return () => {
      this.directMessageHandlers.delete(handler);
    };
  }

  /**
   * Avisa cuando la conexión se restablece después de una caída. No se dispara
   * en la primera conexión: los consumidores ya cargan su estado inicial por
   * REST y así se evita duplicar esa carga.
   */
  onReconnect(handler: () => void): () => void {
    this.reconnectHandlers.add(handler);
    return () => {
      this.reconnectHandlers.delete(handler);
    };
  }

  /** Envía el mensaje y resuelve cuando llega su ACK. */
  sendMessage(channelId: string, content: string): Promise<ServerMessage> {
    return this.requestSend({type: 'message.send', channelId, content});
  }

  /** Envía un DM al username. El ACK trae el ID de la conversación. */
  sendDirectMessage(
    recipientUsername: string,
    content: string,
  ): Promise<ServerMessage> {
    return this.requestSend({type: 'dm.send', recipientUsername, content});
  }

  /**
   * Vincula la reserva al mensaje antes de transferir bytes. El caller conserva
   * el intento para reintentar con los mismos IDs si se pierde una respuesta.
   */
  async sendAttachment(
    target: AttachmentTarget,
    content: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ServerMessage>> {
    if (this.attachmentAttempts.has(attempt.nonce)) {
      throw new MessagingSocketError(
        'El adjunto ya se está enviando',
        'attachment_in_progress',
      );
    }

    this.attachmentAttempts.add(attempt.nonce);
    try {
      const reservation = await this.prepareAttachment(target, attempt);
      const frame: SendFrame =
        target.channelId !== undefined
          ? {type: 'message.send', channelId: target.channelId, content}
          : {
              type: 'dm.send',
              recipientUsername: target.recipientUsername,
              content,
            };
      const message = await this.requestSend(
        frame,
        attempt.nonce,
        reservation.uploadId,
      );
      return {message, reservation};
    } finally {
      this.attachmentAttempts.delete(attempt.nonce);
    }
  }

  checkAttachment(
    uploadId: string,
    messageId: string,
  ): Promise<AttachmentUploadStatus> {
    return this.requestResponse(
      {
        type: 'attachment.check',
        requestId: this.createNonce(),
        uploadId,
        messageId,
      },
      'attachment.status',
      frame => {
        const status = frame['status'];
        if (
          frame['uploadId'] === uploadId &&
          (status === 'pending' ||
            status === 'confirmed' ||
            status === 'closed')
        ) {
          return status;
        }
        throw new MessagingSocketError(
          'No se pudo verificar el estado del archivo',
          'invalid_attachment_status',
        );
      },
    );
  }

  private prepareAttachment(
    target: AttachmentTarget,
    {requestId, filename}: AttachmentSendAttempt,
  ): Promise<AttachmentReservation> {
    return this.requestResponse(
      {
        type: 'attachment.prepare',
        requestId,
        filename: filename.trim(),
        ...target,
      },
      'attachment.prepared',
      frame => {
        const grant = parseAttachmentReservation(frame);
        if (!grant) {
          throw new MessagingSocketError(
            'La reserva recibida no es válida',
            'invalid_attachment_reservation',
          );
        }
        if (Date.parse(grant.expiresAt) <= Date.now()) {
          throw new MessagingSocketError(
            'La reserva del archivo venció',
            'attachment_reservation_expired',
          );
        }
        return grant;
      },
    );
  }

  /** Envía un frame con `requestId` y espera su respuesta (o el `error` con ese mismo id). */
  private requestResponse<Result>(
    frame: Record<string, unknown> & {requestId: string},
    responseType: PendingRequest['responseType'],
    parse: (response: Record<string, unknown>) => Result,
    timeout: {message: string; code: string} = {
      message: 'El servidor no respondió sobre el adjunto a tiempo',
      code: 'attachment_timeout',
    },
  ): Promise<Result> {
    if (!this.ready) {
      return Promise.reject(
        new Error('La conexión de mensajería no está lista'),
      );
    }
    const {requestId} = frame;
    if (this.pendingRequests.has(requestId)) {
      return Promise.reject(
        new MessagingSocketError(
          'La solicitud del adjunto ya está en curso',
          'attachment_in_progress',
        ),
      );
    }
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pendingRequests.delete(requestId);
        reject(new MessagingSocketError(timeout.message, timeout.code));
      }, this.sendTimeoutMs);
      this.pendingRequests.set(requestId, {
        responseType,
        reject,
        timer,
        accept: response => {
          try {
            resolve(parse(response));
          } catch (error) {
            reject(error);
          }
        },
      });
      try {
        this.send(frame);
      } catch (error) {
        this.takeRequest(requestId);
        reject(error);
      }
    });
  }

  private requestSend(
    frame: SendFrame,
    nonceOverride?: string,
    attachmentUploadId?: string,
  ): Promise<ServerMessage> {
    if (!this.ready) {
      return Promise.reject(
        new Error('La conexión de mensajería no está lista'),
      );
    }
    if (!frame.content.trim() && !attachmentUploadId) {
      return Promise.reject(
        new MessagingSocketError('El mensaje está vacío', 'invalid_payload'),
      );
    }
    const nonce = nonceOverride ?? this.createNonce();
    if (this.pendingSends.has(nonce) || this.pendingActions.has(nonce)) {
      return Promise.reject(new Error('El envío ya está en curso'));
    }
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pendingSends.delete(nonce);
        reject(new Error('El servidor no confirmó el mensaje'));
      }, this.sendTimeoutMs);
      this.pendingSends.set(nonce, {
        resolve,
        reject,
        channelId: frame.type === 'message.send' ? frame.channelId : undefined,
        content: frame.content,
        attachmentUploadId,
        timer,
      });
      try {
        this.send({
          ...frame,
          nonce,
          ...(attachmentUploadId ? {attachmentUploadId} : {}),
        });
      } catch (error) {
        clearTimeout(timer);
        this.pendingSends.delete(nonce);
        reject(error);
      }
    });
  }

  /** Edita un DM y resuelve cuando llega su `ack`. */
  editDirectMessage(messageId: string, content: string): Promise<void> {
    return this.requestAction(
      {type: 'dm.edit', messageId, content},
      'El servidor no confirmó la edición',
    );
  }

  /** Elimina un DM y resuelve cuando llega su `ack`. */
  deleteDirectMessage(messageId: string): Promise<void> {
    return this.requestAction(
      {type: 'dm.delete', messageId},
      'El servidor no confirmó la eliminación',
    );
  }

  /** Edita el mensaje y resuelve cuando llega su `ack`. */
  editMessage(messageId: string, content: string): Promise<void> {
    return this.requestAction(
      {type: 'message.edit', messageId, content},
      'El servidor no confirmó la edición',
    );
  }

  /** Elimina el mensaje y resuelve cuando llega su `ack`. */
  deleteMessage(messageId: string): Promise<void> {
    return this.requestAction(
      {type: 'message.delete', messageId},
      'El servidor no confirmó la eliminación',
    );
  }

  /** Agrega la reacción o la quita si el usuario ya había elegido ese emoji. */
  toggleReaction(messageId: string, emoji: string): Promise<void> {
    return this.requestAction(
      {type: 'reaction.toggle', messageId, emoji},
      'El servidor no confirmó la reacción',
    );
  }

  /** Cierra la conexión y cancela reconexiones; se usa al cerrar sesión. */
  /** Estado de actividad visible de hasta 100 usuarios (`presence.query`). */
  queryPresence(
    usernames: readonly string[],
    requestId: string = this.createNonce(),
  ): Promise<Record<string, PresenceStatus>> {
    return this.requestResponse(
      {type: 'presence.query', requestId, usernames: [...usernames]},
      'presence.statuses',
      frame => parsePresenceStatuses(frame['statuses']),
      {
        message: 'El servidor no respondió el estado de actividad a tiempo',
        code: 'presence_timeout',
      },
    );
  }

  close(): void {
    this.closedByUser = true;
    this.clearReconnect();
    this.rejectPending(new Error('La conexión de mensajería se cerró'));
    this.handlers.clear();
    this.activityHandlers.clear();
    this.mentionHandlers.clear();
    this.lastSeqByChannel.clear();
    this.lastChangeSeqByChannel.clear();
    this.recentMessages.clear();
    this.directMessageHandlers.clear();
    this.reconnectHandlers.clear();
    this.hasConnected = false;

    const socket = this.socket;
    this.socket = null;
    this.ready = false;
    socket?.close(1000, 'client closed');
  }

  private ensureConnected(): void {
    if (this.socket || this.closedByUser || this.reconnectTimer) {
      return;
    }
    const token = this.getAccessToken();
    if (!token) {
      return;
    }

    const socket = this.createSocket(toWebSocketUrl(this.baseUrl, token));
    this.socket = socket;
    socket.onmessage = event => this.handleMessage(event.data);
    socket.onclose = event => this.handleClose(event.code);
  }

  private handleMessage(data: unknown): void {
    if (typeof data !== 'string') {
      return;
    }

    let frame: Record<string, unknown>;
    try {
      frame = JSON.parse(data) as Record<string, unknown>;
    } catch {
      return;
    }

    const type = typeof frame['type'] === 'string' ? frame['type'] : '';
    switch (type) {
      case 'ready':
        this.handleReady();
        break;
      case 'message.created':
        this.handleCreated(frame['message']);
        break;
      case 'message.updated':
        this.handleUpdated(frame['message']);
        break;
      case 'message.deleted':
        this.handleDeleted(frame);
        break;
      case 'reaction.updated':
        this.handleReaction(frame);
        break;
      case 'channel.activity':
        this.handleActivity(frame);
        break;
      case 'mention.created':
        this.handleMention(frame);
        break;
      case 'resync_required':
        this.handleResync(String(frame['channelId']));
        break;
      case 'attachment.prepared':
      case 'attachment.status':
      case 'presence.statuses':
        this.handleRequestResponse(frame);
        break;
      case 'ack':
        this.handleAck(frame);
        break;
      case 'error':
        this.handleError(frame);
        break;
      default:
        break;
    }
  }

  private handleReady(): void {
    const reconnected = this.hasConnected;
    this.hasConnected = true;
    this.ready = true;
    this.reconnectAttempt = 0;
    for (const channelId of this.handlers.keys()) {
      this.sendSubscribe(channelId);
    }
    if (reconnected) {
      for (const handler of this.reconnectHandlers) {
        handler();
      }
    }
  }

  private handleCreated(payload: unknown): void {
    const message = toServerMessage(payload);
    if (!message || this.recentMessages.has(message.id)) {
      return;
    }

    // Con el fan-out, eventos de distintas instancias pueden llegar fuera de orden: se
    // deduplica por id y el `seq` solo avanza para la reconexión.
    this.rememberMessage(message);
    if (message.conversationId) {
      for (const handler of this.directMessageHandlers) {
        handler({type: 'created', message});
      }
      return;
    }
    if (!message.channelId) {
      return;
    }
    this.advanceLastSeq(message.channelId, message.seq);
    if (message.changeSeq !== undefined) {
      this.advanceLastChangeSeq(message.channelId, message.changeSeq);
    }
    this.emitChannel(message.channelId, {type: 'created', message});
  }

  private handleUpdated(payload: unknown): void {
    const message = toServerMessage(payload);
    if (!message) {
      return;
    }

    // La edición conserva el `seq`; el cursor de cambios sí avanza.
    if (message.channelId && message.changeSeq !== undefined) {
      this.advanceLastChangeSeq(message.channelId, message.changeSeq);
    }
    if (this.recentMessages.has(message.id)) {
      this.recentMessages.set(message.id, message);
    }
    if (message.conversationId) {
      for (const handler of this.directMessageHandlers) {
        handler({type: 'updated', message});
      }
      return;
    }
    if (!message.channelId) {
      return;
    }
    this.emitChannel(message.channelId, {type: 'updated', message});
  }

  private handleDeleted(frame: Record<string, unknown>): void {
    const conversationId =
      typeof frame['conversationId'] === 'string'
        ? frame['conversationId']
        : null;
    const channelId =
      typeof frame['channelId'] === 'string' ? frame['channelId'] : null;
    const messageId =
      typeof frame['messageId'] === 'string' ? frame['messageId'] : null;
    const seq = typeof frame['seq'] === 'number' ? frame['seq'] : null;
    const changeSeq =
      typeof frame['changeSeq'] === 'number' ? frame['changeSeq'] : null;
    if (!messageId || seq === null) {
      return;
    }

    if (conversationId) {
      for (const handler of this.directMessageHandlers) {
        handler({type: 'deleted', messageId, conversationId, seq});
      }
      return;
    }
    if (!channelId) {
      return;
    }

    this.advanceLastSeq(channelId, seq);
    if (changeSeq !== null) {
      this.advanceLastChangeSeq(channelId, changeSeq);
    }
    this.emitChannel(channelId, {type: 'deleted', messageId, seq});
  }

  private handleReaction(frame: Record<string, unknown>): void {
    const channelId =
      typeof frame['channelId'] === 'string' ? frame['channelId'] : null;
    const messageId =
      typeof frame['messageId'] === 'string' ? frame['messageId'] : null;
    const emoji = typeof frame['emoji'] === 'string' ? frame['emoji'] : null;
    const usernames = Array.isArray(frame['usernames'])
      ? frame['usernames'].filter(
          (value): value is string => typeof value === 'string',
        )
      : null;
    if (!channelId || !messageId || !emoji || !usernames) {
      return;
    }
    this.emitChannel(channelId, {
      type: 'reaction',
      messageId,
      reaction: {emoji, usernames},
    });
  }

  private handleActivity(frame: Record<string, unknown>): void {
    const channelId =
      typeof frame['channelId'] === 'string' ? frame['channelId'] : null;
    const serverId =
      typeof frame['serverId'] === 'string' ? frame['serverId'] : null;
    const seq = typeof frame['seq'] === 'number' ? frame['seq'] : null;
    if (!channelId || !serverId || seq === null) {
      return;
    }

    for (const handler of this.activityHandlers) {
      handler({channelId, serverId, seq});
    }
  }

  private handleMention(frame: Record<string, unknown>): void {
    const message = toServerMessage(frame['message']);
    const channelId =
      typeof frame['channelId'] === 'string'
        ? frame['channelId']
        : message?.channelId;
    const serverId =
      typeof frame['serverId'] === 'string' ? frame['serverId'] : null;
    if (!message || !channelId || !serverId) {
      return;
    }

    // No se recuerda ni avanza el `seq`: si el canal está abierto, el `message.created`
    // también llega por la suscripción y la mención no debe suprimirlo por deduplicación.
    for (const handler of this.mentionHandlers) {
      handler({channelId, serverId, message});
    }
  }

  private handleResync(channelId: string): void {
    // El delta superó el tope: el ViewModel recarga la página por REST.
    this.lastSeqByChannel.delete(channelId);
    this.lastChangeSeqByChannel.delete(channelId);
    this.emitChannel(channelId, {type: 'resync_required'});
  }

  private takeRequest(requestId: unknown): PendingRequest | undefined {
    if (typeof requestId !== 'string') return undefined;
    const pending = this.pendingRequests.get(requestId);
    if (!pending) return undefined;
    clearTimeout(pending.timer);
    this.pendingRequests.delete(requestId);
    return pending;
  }

  private handleRequestResponse(frame: Record<string, unknown>): void {
    const requestId = frame['requestId'];
    if (typeof requestId !== 'string') return;
    const pending = this.pendingRequests.get(requestId);
    if (pending && pending.responseType === frame['type']) {
      this.takeRequest(requestId)?.accept(frame);
    }
  }

  private handleAck(frame: Record<string, unknown>): void {
    const nonce = typeof frame['nonce'] === 'string' ? frame['nonce'] : null;
    const messageId =
      typeof frame['messageId'] === 'string' ? frame['messageId'] : null;
    const seq = typeof frame['seq'] === 'number' ? frame['seq'] : null;
    if (!nonce || !messageId || seq === null) {
      return;
    }

    const pendingAction = this.pendingActions.get(nonce);
    if (pendingAction) {
      clearTimeout(pendingAction.timer);
      this.pendingActions.delete(nonce);
      pendingAction.resolve();
      return;
    }

    const pending = this.pendingSends.get(nonce);
    if (!pending) {
      return;
    }

    const conversationId =
      typeof frame['conversationId'] === 'string'
        ? frame['conversationId']
        : undefined;

    clearTimeout(pending.timer);
    this.pendingSends.delete(nonce);
    const attachment = parseMessageAttachment(frame['attachment']);
    if (
      pending.attachmentUploadId &&
      attachment?.uploadId !== pending.attachmentUploadId
    ) {
      pending.reject(
        new MessagingSocketError(
          'El servidor no confirmó el vínculo del archivo',
          'invalid_attachment_ack',
        ),
      );
      return;
    }
    const recent = this.recentMessages.get(messageId);
    if (recent) {
      const newer = recent.attachment;
      const ackAttachment =
        attachment &&
        newer?.uploadId === attachment.uploadId &&
        newer.status === 'confirmed'
          ? newer
          : attachment;
      pending.resolve(
        ackAttachment ? {...recent, attachment: ackAttachment} : recent,
      );
      return;
    }
    pending.resolve({
      id: messageId,
      seq,
      ...(conversationId ? {conversationId} : {channelId: pending.channelId}),
      author: '',
      content: pending.content,
      createdAt: new Date().toISOString(),
      editedAt: null,
      mentions: toMentions(frame['mentions']),
      ...(attachment ? {attachment} : {}),
    });
  }

  private handleError(frame: Record<string, unknown>): void {
    const detail =
      typeof frame['detail'] === 'string'
        ? frame['detail']
        : 'Error de mensajería';
    const code = typeof frame['code'] === 'string' ? frame['code'] : null;
    const preparation = this.takeRequest(frame['requestId']);
    if (preparation) {
      preparation.reject(new MessagingSocketError(detail, code));
      return;
    }
    const nonce = typeof frame['nonce'] === 'string' ? frame['nonce'] : null;
    if (!nonce) {
      return;
    }
    const pendingAction = this.pendingActions.get(nonce);
    if (pendingAction) {
      clearTimeout(pendingAction.timer);
      this.pendingActions.delete(nonce);
      pendingAction.reject(new MessagingSocketError(detail, code));
      return;
    }

    const pending = this.pendingSends.get(nonce);
    if (!pending) {
      return;
    }

    clearTimeout(pending.timer);
    this.pendingSends.delete(nonce);
    pending.reject(new MessagingSocketError(detail, code));
  }

  private handleClose(code: number): void {
    this.socket = null;
    this.ready = false;
    if (this.closedByUser) {
      return;
    }
    this.rejectAttachmentWork(
      new Error('La conexión se cerró antes de confirmar el adjunto'),
    );

    if (code === TOKEN_EXPIRED_CLOSE_CODE) {
      void this.reconnectWithFreshToken();
      return;
    }
    this.scheduleReconnect();
  }

  private async reconnectWithFreshToken(): Promise<void> {
    try {
      await this.refreshSession();
    } catch {
      // Sin refresh válido no hay reconexión: el AuthProvider cierra la sesión.
      return;
    }

    if (!this.closedByUser) {
      this.reconnectAttempt = 0;
      this.ensureConnected();
    }
  }

  private scheduleReconnect(): void {
    if (
      this.closedByUser ||
      this.reconnectTimer ||
      (this.handlers.size === 0 &&
        this.activityHandlers.size === 0 &&
        this.mentionHandlers.size === 0 &&
        this.directMessageHandlers.size === 0)
    ) {
      return;
    }

    const delay = this.reconnectDelayMs(this.reconnectAttempt);
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.ensureConnected();
    }, delay);
  }

  private clearReconnect(): void {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }

  private emitChannel(channelId: string, event: MessagingSocketEvent): void {
    const listeners = [...(this.handlers.get(channelId) ?? [])];
    for (const {handler} of listeners) {
      try {
        handler(event);
      } catch {
        /* Una vista no interrumpe las demás. */
      }
    }
  }

  private sendSubscribe(channelId: string): void {
    const afterSeq = this.lastSeqByChannel.get(channelId);
    const afterChangeSeq = this.lastChangeSeqByChannel.get(channelId);
    this.send({
      type: 'subscribe',
      channelId,
      ...(afterSeq !== undefined ? {afterSeq} : {}),
      ...(afterChangeSeq !== undefined ? {afterChangeSeq} : {}),
    });
  }

  private requestAction(
    frame: Record<string, unknown>,
    timeoutMessage: string,
  ): Promise<void> {
    return new Promise((resolve, reject) => {
      if (!this.ready) {
        reject(new Error('La conexión de mensajería no está lista'));
        return;
      }

      const nonce = this.createNonce();
      const timer = setTimeout(() => {
        this.pendingActions.delete(nonce);
        reject(new Error(timeoutMessage));
      }, this.sendTimeoutMs);
      this.pendingActions.set(nonce, {resolve, reject, timer});
      this.send({...frame, nonce});
    });
  }

  sendServerWatch(serverId: string | null): string {
    if (!this.ready || !this.socket)
      throw new Error('La conexión de mensajería todavía no está lista.');
    const requestId = this.createNonce();
    this.send({type: 'server.watch.set', serverId, requestId});
    return requestId;
  }

  private send(frame: Record<string, unknown>): void {
    this.socket?.send(JSON.stringify(frame));
  }

  private advanceLastSeq(channelId: string, seq: number): void {
    const previous = this.lastSeqByChannel.get(channelId);
    if (previous === undefined || seq > previous) {
      this.lastSeqByChannel.set(channelId, seq);
    }
  }

  private advanceLastChangeSeq(channelId: string, changeSeq: number): void {
    const previous = this.lastChangeSeqByChannel.get(channelId);
    if (previous === undefined || changeSeq > previous) {
      this.lastChangeSeqByChannel.set(channelId, changeSeq);
    }
  }

  private rememberMessage(message: ServerMessage): void {
    this.recentMessages.set(message.id, message);
    if (this.recentMessages.size > MAX_RECENT_MESSAGES) {
      const oldest = this.recentMessages.keys().next().value;
      if (oldest !== undefined) {
        this.recentMessages.delete(oldest);
      }
    }
  }

  private rejectAttachmentWork(error: Error): void {
    for (const requestId of this.pendingRequests.keys()) {
      this.takeRequest(requestId)?.reject(error);
    }
    for (const [nonce, pending] of this.pendingSends) {
      if (pending.attachmentUploadId) {
        clearTimeout(pending.timer);
        this.pendingSends.delete(nonce);
        pending.reject(error);
      }
    }
  }

  private rejectPending(error: Error): void {
    this.rejectAttachmentWork(error);
    for (const pending of this.pendingSends.values()) {
      clearTimeout(pending.timer);
      pending.reject(error);
    }
    this.pendingSends.clear();
    for (const pending of this.pendingActions.values()) {
      clearTimeout(pending.timer);
      pending.reject(error);
    }
    this.pendingActions.clear();
  }
}

function toServerMessage(payload: unknown): ServerMessage | null {
  if (typeof payload !== 'object' || payload === null) {
    return null;
  }

  const candidate = payload as Record<string, unknown>;
  const channelId =
    typeof candidate['channelId'] === 'string'
      ? candidate['channelId']
      : undefined;
  const conversationId =
    typeof candidate['conversationId'] === 'string'
      ? candidate['conversationId']
      : undefined;
  if (
    typeof candidate['id'] !== 'string' ||
    typeof candidate['seq'] !== 'number' ||
    (!channelId && !conversationId) ||
    typeof candidate['author'] !== 'string' ||
    typeof candidate['content'] !== 'string' ||
    typeof candidate['createdAt'] !== 'string'
  ) {
    return null;
  }

  const changeSeq =
    typeof candidate['changeSeq'] === 'number'
      ? candidate['changeSeq']
      : undefined;
  const editedAt = candidate['editedAt'];
  const reactionValues = candidate['reactions'];
  const hasReactions = Array.isArray(reactionValues);
  const reactions = Array.isArray(reactionValues)
    ? reactionValues.flatMap((value: unknown) => {
        if (typeof value !== 'object' || value === null) return [];
        const reaction = value as Record<string, unknown>;
        if (
          typeof reaction['emoji'] !== 'string' ||
          !Array.isArray(reaction['usernames'])
        ) {
          return [];
        }
        return [
          {
            emoji: reaction['emoji'],
            usernames: reaction['usernames'].filter(
              (username): username is string => typeof username === 'string',
            ),
          },
        ];
      })
    : [];
  const attachment = parseMessageAttachment(candidate['attachment']);
  return {
    ...(attachment ? {attachment} : {}),
    id: candidate['id'],
    seq: candidate['seq'],
    ...(changeSeq !== undefined ? {changeSeq} : {}),
    ...(channelId ? {channelId} : {}),
    ...(conversationId ? {conversationId} : {}),
    author: candidate['author'],
    content: candidate['content'],
    createdAt: candidate['createdAt'],
    editedAt: typeof editedAt === 'string' ? editedAt : null,
    mentions: toMentions(candidate['mentions']),
    ...(hasReactions ? {reactions} : {}),
  };
}

function toMentions(value: unknown): MessageMention[] {
  if (!Array.isArray(value)) {
    return [];
  }
  return value.flatMap(item => {
    if (typeof item !== 'object' || item === null) {
      return [];
    }
    const candidate = item as Record<string, unknown>;
    const kind = candidate['kind'];
    const target = candidate['target'];
    if (
      (kind === 'user' || kind === 'role' || kind === 'everyone') &&
      typeof target === 'string'
    ) {
      return [{kind, target}];
    }
    return [];
  });
}
