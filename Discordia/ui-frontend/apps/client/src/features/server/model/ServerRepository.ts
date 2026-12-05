import type {ServerListDirectory} from './ServerListDirectory';
import type {ServerMemberDirectory} from '../../../shared/cache/ServerMemberDirectory';
import type {MessageWindow} from './MessageWindow';
import type {ChannelDirectory} from './ChannelDirectory';
import type {
  ChannelMessageEvent,
  ChatMessage,
  DirectMessageConversation,
  MessagePage,
  MessageSearchPage,
  AuditLogPage,
  ModerationAuditEntry,
  ModerationReport,
  ModerationReportGroup,
  ReportStatus,
  ReportTargetType,
  ServerBan,
  ServerDetail,
  ServerMember,
  ServerMute,
  ServerSummary,
} from './ServerModel';
import type {
  AttachmentSendAttempt,
  AttachmentSendResult,
  UserProfile,
} from '@discordia/contracts';

export type UpdateServerInput = {
  name?: string;
  description?: string;
  /** Rol por defecto para los miembros nuevos (`null` lo deja sin rol). */
  defaultRoleId?: number | null;
};

export type UpdateCategoryInput = {
  name?: string;
};

/**
 * Mensajes de canal: historial REST, envío por WebSocket y eventos en vivo.
 * `HttpServerRepository` delega en esta pieza todo lo de mensajería.
 */
export type ServerMessageRepository = Pick<
  ServerRepository,
  | 'listMessages'
  | 'getCachedMessages'
  | 'peekMessages'
  | 'messageWindow'
  | 'associateServer'
  | 'listMessagesAround'
  | 'listMessagesAfter'
  | 'searchMessages'
  | 'sendMessage'
  | 'sendMessageWithAttachment'
  | 'editMessage'
  | 'deleteMessage'
  | 'toggleReaction'
  | 'listDirectMessages'
  | 'subscribeToMessages'
>;

/**
 * Fallback de conversaciones de MD para consumidores sin `DirectMessageRepository`.
 * `MockMessageRepository` lo simula.
 */
export type PendingMessageRepository = Pick<
  ServerRepository,
  'listDirectMessages'
>;

export interface ServerRepository {
  serverDirectory?(): ServerListDirectory | undefined;
  memberDirectory?(serverId: string): ServerMemberDirectory | undefined;
  associateServer?(serverId: string, channelIds: string[]): void;
  /** Fuente canónica opcional de canales, con caché y ventanas acotadas. */
  channelDirectory?(serverId: string): ChannelDirectory;
  listServers(): Promise<ServerSummary[]>;
  getServerDetail(serverId: string): Promise<ServerDetail>;
  updateServer(
    serverId: string,
    input: UpdateServerInput,
  ): Promise<ServerSummary>;
  moveChannelToCategory(
    channelId: string,
    categoryId: string | null,
    position: number,
  ): Promise<void>;
  reorderCategory(categoryId: string, position: number): Promise<void>;
  deleteServer(serverId: string): Promise<void>;
  deleteCategory(categoryId: string): Promise<void>;
  updateCategory(
    categoryId: string,
    input: UpdateCategoryInput,
  ): Promise<{id: string; name: string}>;
  /** Copia de la lista por cuenta/servidor, sin red ni consultas de perfiles remotos. */
  getCachedServerMembers?(
    serverId: string,
    ownProfile?: UserProfile | null,
  ): Promise<ServerMember[] | null>;
  listServerMembers(
    serverId: string,
    ownProfile?: UserProfile | null,
  ): Promise<ServerMember[]>;
  /**
   * `DELETE /servers/{id}/members/{username}`: saca al miembro sin impedirle
   * volver a entrar. Requiere `kick_members` o ser propietario.
   */
  kickMember(
    serverId: string,
    username: string,
    reason?: string,
  ): Promise<void>;
  /**
   * `POST /servers/{id}/bans`: expulsa y deja el ban que bloquea el ingreso por
   * invitación. Requiere `ban_members` o ser propietario.
   */
  banMember(serverId: string, username: string, reason?: string): Promise<void>;
  /**
   * `DELETE /servers/{id}/members/me`: el usuario autenticado abandona el
   * servidor. El propietario no puede: falla con `LeaveServerError` `owner`.
   */
  leaveServer(serverId: string): Promise<void>;
  /** `DELETE /servers/{id}/bans/{username}`: levanta el ban. */
  unbanMember(serverId: string, username: string): Promise<void>;
  /**
   * `GET /servers/{id}/bans`: bans vigentes del servidor, del más reciente al
   * más antiguo. Requiere `ban_members` o ser propietario.
   */
  listBans(serverId: string): Promise<ServerBan[]>;
  /**
   * `POST /servers/{id}/mutes`: silencia a un miembro durante `durationSeconds`.
   * Requiere `mute_members` o ser propietario.
   */
  muteMember(
    serverId: string,
    username: string,
    durationSeconds: number,
    reason?: string,
  ): Promise<ServerMute>;
  /** `DELETE /servers/{id}/mutes/{username}`: levanta el silencio antes de que venza. */
  unmuteMember(serverId: string, username: string): Promise<void>;
  /** `GET /servers/{id}/mutes`: silencios vigentes, del más reciente al más antiguo. */
  listMutedMembers(serverId: string): Promise<ServerMute[]>;
  /** Ventana canónica compartida por memoria y vista. */
  messageWindow?(channelId: string): MessageWindow | undefined;
  /** Mensajes en memoria, disponibles sin esperar al almacenamiento. */
  peekMessages?(channelId: string): MessagePage | null;
  /** Disco: ventana reciente o mensajes anteriores a before, sin red. */
  getCachedMessages?(
    channelId: string,
    before?: number,
    direction?: 'older' | 'newer',
  ): Promise<MessagePage | null>;
  /**
   * `GET /servers/{id}/blocked-words`: palabras prohibidas del servidor, en orden
   * alfabético. Requiere `manage_messages` o ser propietario.
   */
  getBlockedWords(serverId: string): Promise<string[]>;
  /**
   * `PUT /servers/{id}/blocked-words`: reemplaza la lista completa de palabras
   * prohibidas. Requiere `manage_messages` o ser propietario.
   */
  updateBlockedWords(serverId: string, words: string[]): Promise<string[]>;
  /**
   * `GET /servers/{id}/audit-log`: registro de auditoría de moderación, de más
   * reciente a más viejo. Requiere `view_audit_log` o ser propietario.
   */
  listAuditLog(
    serverId: string,
    page?: AuditLogPage,
  ): Promise<ModerationAuditEntry[]>;
  /**
   * `POST /servers/{id}/reports`: reporta un mensaje o un usuario. Cualquier
   * miembro puede reportar; un reporte pendiente duplicado falla con
   * `ReportAlreadyPendingError`.
   */
  createReport(
    serverId: string,
    targetType: ReportTargetType,
    targetRef: string,
    reason: string,
    context?: string,
    channelId?: string,
  ): Promise<ModerationReport>;
  /**
   * `GET /servers/{id}/reports`: reportes del servidor, del más reciente al más
   * viejo. `status` filtra; por defecto `pending`. Requiere `manage_reports`.
   */
  listReports(
    serverId: string,
    status?: ReportStatus | 'all',
  ): Promise<ModerationReport[]>;
  /**
   * `GET /servers/{id}/reports/grouped`: reportes del servidor agrupados por target.
   * `status` filtra; por defecto `pending`. Requiere `manage_reports`.
   */
  listReportsGrouped?(
    serverId: string,
    status?: ReportStatus | 'all',
  ): Promise<ModerationReportGroup[]>;
  /**
   * `PATCH /servers/{id}/reports/{reportId}`: marca un reporte resuelto o
   * descartado. Requiere `manage_reports` o ser propietario.
   */
  resolveReport(
    serverId: string,
    reportId: number,
    status: 'resolved' | 'dismissed',
  ): Promise<ModerationReport>;
  /**
   * `PATCH /servers/{id}/reports/{reportId}/resolve-with-actions`: resuelve un reporte
   * con acciones opcionales (borrar mensaje, silenciar, banear, expulsar).
   * Requiere `manage_reports` o ser propietario.
   */
  resolveReportWithActions?(
    serverId: string,
    reportId: number,
    action: {
      status: 'resolved' | 'dismissed';
      deleteMessage?: boolean;
      channelId?: string;
      messageId?: string;
      targetUsername?: string;
      muteUser?: boolean;
      muteDurationSeconds?: number;
      muteReason?: string;
      banUser?: boolean;
      banReason?: string;
      kickUser?: boolean;
      kickReason?: string;
    },
  ): Promise<ModerationReport>;
  /**
   * Historial del canal. Sin `before` trae la última página; con `before` pide
   * la página anterior al menor `seq` recibido (`nextBefore`).
   */
  listMessages(
    channelId: string,
    before?: number,
    options?: {direction?: 'older' | 'newer'; limit?: number},
  ): Promise<MessagePage>;
  /**
   * Página centrada en el mensaje `seq`: trae los anteriores y los posteriores
   * para poder abrir un resultado de búsqueda en su posición.
   */
  listMessagesAround(channelId: string, seq: number): Promise<MessagePage>;
  /** Página siguiente a `afterSeq`, para avanzar desde un mensaje buscado. */
  listMessagesAfter(channelId: string, afterSeq: number): Promise<MessagePage>;
  /**
   * Mensajes de los canales visibles del servidor que contienen `query` y/o
   * fueron escritos por `author`. El servidor acota la búsqueda a sus canales.
   */
  searchMessages(
    serverId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ): Promise<MessageSearchPage>;
  sendMessage(channelId: string, text: string): Promise<ChatMessage>;
  sendMessageWithAttachment?(
    channelId: string,
    text: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ChatMessage>>;
  /**
   * Se suscribe a los eventos en vivo del canal mientras la pantalla lo muestra.
   * Devuelve la función para darse de baja (cambio de canal o desmontaje).
   */
  subscribeToMessages(
    channelId: string,
    onEvent: (event: ChannelMessageEvent) => void,
  ): () => void;
  /** Resuelve con el `ack`; el contenido nuevo llega a todos como evento `updated`. */
  editMessage(
    channelId: string,
    messageId: string,
    text: string,
  ): Promise<void>;
  deleteMessage(channelId: string, messageId: string): Promise<void>;
  /** Agrega o quita la reacción del usuario actual. */
  toggleReaction(
    channelId: string,
    messageId: string,
    emoji: string,
  ): Promise<void>;
  listDirectMessages(): Promise<DirectMessageConversation[]>;
}
