/** Respuesta de server-service (`GET /servers/{id}`, `GET /servers/`). */
export type ServerResponse = {
  serverId: string;
  name: string;
  description: string | null;
  ownerUsername: string;
  defaultRoleId: number | null;
  createdAt: string;
  updatedAt: string;
};

/**
 * `GET /servers/{id}` agrega los permisos efectivos del usuario autenticado sobre el servidor
 * (códigos de `Permission`; el propietario ve solo `administrator`, un no miembro la lista vacía).
 */
export type ServerDetailResponse = ServerResponse & {
  myPermissions: string[];
};

/** Tipo de canal soportado por server-service (`Channel.ChannelType`). */
export type ChannelType = 'TEXT' | 'VOICE';

/** Elemento de `GET /servers/{id}/channels`. */
export type ChannelResponse = {
  channelId: string;
  serverId: string;
  categoryId: string | null;
  position: number;
  name: string;
  topic: string | null;
  type: ChannelType;
  createdAt: string;
};

/** Body de `POST /servers/channels`. */
export type CreateChannelRequest = {
  serverId: string;
  name: string;
  type: ChannelType;
  categoryId?: string;
  topic?: string;
};

/** Elemento de `GET /servers/{id}/categories`. */
export type CategoryResponse = {
  categoryId: string;
  serverId: string;
  name: string;
  position: number;
  createdAt: string;
};

/** Body de `POST /servers/categories`. */
export type CreateCategoryRequest = {
  serverId: string;
  name: string;
};

/** Body de `PATCH /servers/channels/{channelId}`. */
export type UpdateChannelRequest = {
  name?: string;
  topic?: string;
};

/**
 * Body de `PATCH /servers/channels/{channelId}/roles/{roleId}/permissions`.
 * Reemplaza el conjunto completo de permisos del rol en ese canal:
 * un arreglo vacío deja al rol explícitamente sin permisos en ese canal.
 */
export type OverrideChannelRolePermissionsRequest = {
  permissions: string[];
};

/**
 * Respuesta de `GET` y `PATCH /servers/channels/{channelId}/roles/{roleId}/permissions`.
 * Los permisos vigentes del rol en ese canal, en el orden del catálogo. El `GET`
 * devuelve los permisos del rol en el servidor mientras no haya sobrescritura
 * en ese canal (estado inicial del editor); a partir de ahí, los de la
 * sobrescritura.
 */
export type ChannelRolePermissionsOverrideResponse = {
  channelId: string;
  roleId: number;
  permissions: string[];
};

/**
 * Elemento de `GET /servers/{id}/members` y respuesta de
 * `POST /servers/invitations/{token}/join`.
 */
export type ServerMemberResponse = {
  serverId: string;
  username: string;
  joinedAt: string;
  /**
   * Nombres de los roles asignados al miembro, `@everyone` incluido. El backend
   * los resuelve por nombre, así que no hay ids ni posiciones en esta respuesta:
   * la jerarquía se cruza con `GET /servers/{id}/roles`.
   */
  roles: string[];
};

/** Body de `POST /servers/{id}/bans`: expulsa al miembro y deja el ban. */
export type BanMemberRequest = {
  username: string;
};

/** Elemento de `GET /servers/{id}/bans`: ban vigente de un usuario. */
export type ServerBanResponse = {
  serverId: string;
  username: string;
  bannedBy: string;
  bannedAt: string;
  reason?: string | null;
};

/** Body de `POST /servers/{id}/mutes`: silencia temporalmente a un miembro. */
export type MuteMemberRequest = {
  username: string;
  /** Duración del silencio en segundos (máximo una semana). */
  durationSeconds: number;
  /** Motivo opcional que queda registrado en la auditoría de moderación. */
  reason?: string;
};

/** Elemento de `GET /servers/{id}/mutes` y respuesta de `POST /servers/{id}/mutes`. */
export type ServerMuteResponse = {
  serverId: string;
  username: string;
  mutedBy: string;
  mutedAt: string;
  mutedUntil: string;
};

/** Respuesta de `GET` y `PUT /servers/{id}/blocked-words`. */
export type ServerBlockedWordsResponse = {
  /** Palabras prohibidas, normalizadas a minúsculas y en orden alfabético. */
  words: string[];
};

/** Body de `PUT /servers/{id}/blocked-words`: reemplaza la lista completa. */
export type UpdateBlockedWordsRequest = {
  words: string[];
};

/**
 * Acción registrada en el log de auditoría. Los clientes deben tolerar valores nuevos que el
 * servidor agregue en el futuro.
 */
export type ModerationAuditAction =
  | 'ban'
  | 'unban'
  | 'kick'
  | 'mute'
  | 'unmute'
  | 'role_created'
  | 'role_updated'
  | 'role_deleted'
  | 'role_assigned'
  | 'role_revoked'
  | 'server_created'
  | 'server_updated'
  | 'server_deleted'
  | 'ownership_transfer_requested'
  | 'ownership_transfer_accepted'
  | 'ownership_transfer_rejected'
  | 'blocked_words_updated'
  | 'channel_created'
  | 'channel_updated'
  | 'channel_deleted'
  | 'channel_permissions_overridden'
  | 'category_created'
  | 'category_updated'
  | 'category_deleted'
  | 'message_deleted'
  | 'report_created'
  | 'report_resolved'
  | 'report_resolved_with_actions'
  | 'invitation_generated'
  | 'invitation_revoked'
  | 'invitation_used'
  | 'emoji_uploaded'
  | 'emoji_deleted'
  | 'server_icon_updated'
  | 'server_icon_removed';

/** Elemento de `GET /servers/{id}/audit-log`. */
export type ModerationAuditEntryResponse = {
  /** Identificador estable derivado del timestamp del evento en Loki. */
  entryId: number;
  action: ModerationAuditAction;
  /** Username de quien ejecutó la acción. */
  actor: string;
  /**
   * Objetivo de la acción: username en sanciones, nombre en canales y categorías, o referencia
   * opaca en reportes.
   */
  target: string | null;
  /** Nombre del rol involucrado; nulo si no aplica. */
  roleName: string | null;
  createdAt: string;
  /** Motivo de la sanción o del reporte; nulo si no aplica. */
  reason?: string | null;
  /** Reporte involucrado; nulo si no aplica. */
  reportId?: number | null;
  /** Canal involucrado; nulo si no aplica. */
  channelId?: string | null;
  /** Categoría involucrada; nula si no aplica. */
  categoryId?: string | null;
  /** Mensaje involucrado; nulo si no aplica. */
  messageId?: string | null;
  /** Nombre anterior del servidor; nulo si no aplica. */
  oldName?: string | null;
  /** Nombre nuevo del servidor; nulo si no aplica. */
  newName?: string | null;
  /** Descripción anterior del servidor; nula si no aplica. */
  oldDescription?: string | null;
  /** Descripción nueva del servidor; nula si no aplica. */
  newDescription?: string | null;
  /** Rol por defecto anterior; nulo si no aplica. */
  oldDefaultRoleId?: number | null;
  /** Rol por defecto nuevo; nulo si no aplica. */
  newDefaultRoleId?: number | null;
  /** Cantidad de palabras prohibidas; nula si no aplica. */
  wordsCount?: number | null;
  /** Estado del reporte; nulo si no aplica. */
  reportStatus?: string | null;
  /** Acciones aplicadas al resolver el reporte; nulo si no aplica. */
  actionsTaken?: string | null;
  /** Username destino de una transferencia de propiedad; nulo si no aplica. */
  targetUsername?: string | null;
};

/** Tipo de contenido reportado en un servidor. */
export type ReportTargetType = 'message' | 'user';

/** Estado de un reporte de moderación. */
export type ReportStatus = 'pending' | 'resolved' | 'dismissed';

/** Body de `POST /servers/{id}/reports`: reportar un mensaje o un usuario. */
export type CreateReportRequest = {
  targetType: ReportTargetType;
  /** Id del mensaje (si `targetType` es message) o username (si es user). */
  targetRef: string;
  /** Canal del mensaje; se envía automáticamente al reportar un mensaje. */
  channelId?: string;
  reason: string;
  /** Extracto y autor del mensaje; se ignora para reportes de usuario. */
  context?: string;
};

/** Body de `PATCH /servers/{id}/reports/{reportId}`. */
export type ResolveReportRequest = {
  status: 'resolved' | 'dismissed';
};

/** Elemento de `GET /servers/{id}/reports`. */
export type ServerReportResponse = {
  reportId: number;
  reporter: string;
  targetType: ReportTargetType;
  targetRef: string;
  messageChannelId: string | null;
  reason: string;
  context: string | null;
  status: ReportStatus;
  createdAt: string;
};

/**
 * Elemento de `GET /servers/{id}/roles`.
 *
 * `roleId` es `int64` en el backend (BIGSERIAL, no uuidv7 como categorías y
 * canales). Se representa como `number`: son ids que asigna el propio servidor
 * y nunca están cerca del límite seguro de `Number.MAX_SAFE_INTEGER`.
 */
export type RoleResponse = {
  roleId: number;
  serverId: string;
  name: string;
  color: string;
  position: number;
  createdAt: string;
  /**
   * Códigos de los permisos vigentes del rol (`Permission` de server-service), en
   * el orden del catálogo. Puede estar vacío.
   */
  permissions: string[];
};

/** Body de `POST /servers/{id}/roles`. */
export type CreateRoleRequest = {
  name: string;
  color: string;
  /** Si se omite, el rol empieza sin permisos. */
  permissions?: string[];
};

/**
 * Body de `PATCH /servers/{id}/roles/{roleId}`. Los cuatro campos son
 * opcionales: el backend solo aplica los que llegan. `permissions` reemplaza al
 * conjunto completo (un arreglo vacío le quita todos los permisos).
 */
export type UpdateRoleRequest = {
  name?: string;
  color?: string;
  position?: number;
  permissions?: string[];
};

/** Respuesta de `POST /servers/{id}/members/{username}/roles/{roleId}`. */
export type MemberRoleResponse = {
  serverId: string;
  memberUsername: string;
  roleId: number;
  assignedAt: string;
};

/** Body opcional de `POST /servers/{id}/invitations`. */
export type CreateServerInvitationRequest = {
  /** Segundos hasta que vence (máx. 7 días). Si se omite vence a los 7 días; `0` = no vence. */
  maxAgeSeconds?: number;
  /** Usos máximos (máx. 100). Si se omite o es `0`, son ilimitados. */
  maxUses?: number;
};

/**
 * Respuesta de `POST /servers/{id}/invitations`. El `token` se devuelve solo en
 * esta respuesta: el backend guarda únicamente su hash.
 */
export type ServerInvitationResponse = {
  token: string;
  serverId: string;
  createdBy: string;
  createdAt: string;
  expiresAt: string | null;
  maxUses: number | null;
};

/** Invitación activa administrable, sin token ni hash. */
export type ActiveServerInvitationResponse = {
  invitationId: string;
  serverId: string;
  createdBy: string;
  createdAt: string;
  expiresAt: string | null;
  maxUses: number | null;
  useCount: number;
};

/** Body de `POST /servers/{id}/ownership-transfers`. */
export type CreateOwnershipTransferRequest = {
  targetUsername: string;
};

export type OwnershipTransferStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';

/**
 * Transferencia de propiedad de un servidor. La devuelven el `POST` que la
 * inicia, `GET /servers/{id}/ownership-transfers` (la pendiente del servidor),
 * `GET /servers/users/me/ownership-transfers` (las recibidas) y `accept`/`reject`.
 */
export type OwnershipTransferResponse = {
  transferId: string;
  serverId: string;
  serverName: string;
  fromUsername: string;
  toUsername: string;
  status: OwnershipTransferStatus;
  createdAt: string;
  respondedAt: string | null;
};

/**
 * Canal del layout agrupado: el canal y los permisos efectivos del usuario autenticado sobre
 * él (códigos de `Permission`; el silencio temporal viaja ya aplicado).
 */
export type ChannelWithPermissionsResponse = {
  channel: ChannelResponse;
  myPermissions: string[];
};

/** Respuesta de `GET /servers/{id}/channels/grouped`: layout completo ordenado. */
export type ServerChannelsResponse = {
  categories: {
    category: CategoryResponse;
    channels: ChannelWithPermissionsResponse[];
  }[];
  uncategorized: ChannelWithPermissionsResponse[];
};
