import type {
  AttachmentSendAttempt,
  AttachmentSendResult,
} from '@discordia/contracts';

import type {
  ChannelMessageEvent,
  ChatMessage,
  DirectMessageConversation,
  DirectMessageSearchPage,
  MessagePage,
} from '../../server/model/ServerModel';

/**
 * Mensajes directos: listado, historial, envío por WebSocket y eventos en vivo.
 * Vive separado de `ServerRepository` para que la mensajería de canales y la de
 * DMs puedan evolucionar sin obligar a todos los mocks de servidores a
 * implementar los mismos métodos.
 */
export interface DirectMessageRepository {
  listDirectMessages(): Promise<DirectMessageConversation[]>;
  listDirectMessageHistory(
    conversationId: string,
    before?: number,
  ): Promise<MessagePage>;
  /** Página alrededor de un `seq` para abrir un resultado de búsqueda con contexto. */
  listDirectMessageHistoryAround(
    conversationId: string,
    seq: number,
  ): Promise<MessagePage>;
  searchDirectMessages(
    conversationId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ): Promise<DirectMessageSearchPage>;
  sendDirectMessage(
    recipientUsername: string,
    text: string,
  ): Promise<ChatMessage>;
  sendDirectMessageWithAttachment?(
    recipientUsername: string,
    text: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ChatMessage>>;
  /** Solo el autor puede editar; el evento `updated` propaga el cambio. */
  editDirectMessage(messageId: string, text: string): Promise<void>;
  /** Solo el autor puede eliminar; el evento `deleted` retira el mensaje. */
  deleteDirectMessage(messageId: string): Promise<void>;
  subscribeToDirectMessages(
    conversationId: string,
    onEvent: (event: ChannelMessageEvent) => void,
  ): () => void;
  /** Avisos de cualquier DM, para refrescar el listado y los no leídos. */
  subscribeToAllDirectMessages(
    onMessage: (conversationId: string) => void,
  ): () => void;
  /** DMs nuevos de otras personas (no ediciones, borrados ni los propios), para avisar con sonido. */
  subscribeToIncomingDirectMessages(
    onMessage: (conversationId: string) => void,
  ): () => void;
  /** Aviso de reconexión del WebSocket para recuperar lo perdido por REST. */
  subscribeToReconnect(onReconnect: () => void): () => void;
  markDirectMessageRead(
    conversationId: string,
    lastReadSeq: number,
  ): Promise<void>;
}
