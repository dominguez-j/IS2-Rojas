import type {AvatarCrop, MessageAttachment} from '@discordia/contracts';

export type ChannelKind = 'text' | 'announcement' | 'voice';

/** Mención resuelta por messaging-service: se usa para resaltar el texto. */
export type MessageMentionKind = 'user' | 'role' | 'everyone';

export interface MessageMention {
  kind: MessageMentionKind;
  target: string;
  /** La mención incluye al usuario actual; solo lo completa el cliente. */
  self?: boolean;
}

export interface Channel {
  id: string;
  name: string;
  kind: ChannelKind;
  index: number;
  description?: string;
  topic?: string;
  /** Tiene mensajes de otros que el usuario todavía no vio. */
  hasUnread?: boolean;
  /** Tiene una mención vigente sin leer. */
  hasMention?: boolean;
  /** Cantidad de mensajes con mención sin leer. */
  mentionCount?: number;
  /**
   * Códigos de permisos efectivos sobre este canal: los aporta el layout agrupado y
   * viajan netos del silencio temporal. No lo definen ni el detalle ni los mocks.
   */
  myPermissions?: string[];
}

export interface ChannelCategory {
  /** Cantidad real del servidor, aunque solo se muestre una ventana. */
  totalCount?: number;
  id: string;
  title: string;
  index: number;
  channels: Channel[];
}

export interface ServerSummary {
  id: string;
  name: string;
  label: string;
  color: string;
  /** Ícono del servidor (URL firmada de la miniatura o del original). */
  photo?: string | null;
  /** Recorte con el que se muestra el ícono. */
  photoCrop?: AvatarCrop | null;
  /**
   * Rol por defecto de los miembros nuevos: `@everyone` salvo que el propietario
   * haya configurado un rol extra, que se suma a aquel.
   */
  defaultRoleId?: number | null;
  /** Username del propietario: el único que no puede abandonar el servidor. */
  ownerUsername: string;
  /** Algún canal del servidor tiene mensajes que el usuario todavía no vio. */
  hasUnread?: boolean;
  /** Algún canal del servidor tiene una mención vigente sin leer. */
  hasMention?: boolean;
  /** Cantidad de menciones sin leer en todos sus canales. */
  mentionCount?: number;
}

export interface ServerDetail extends ServerSummary {
  description?: string;
  categories: ChannelCategory[];
  /**
   * Permisos efectivos del usuario autenticado sobre el servidor, tal como los calcula el
   * backend (`myPermissions` de `GET /servers/{id}`): con ellos se muestran u ocultan las
   * secciones de configuración sin re-derivar los permisos de la lista de roles.
   */
  myPermissions: string[];
}

export interface ChatMessage {
  /** Fechas absolutas para persistencia y proyección de los textos de hora. */
  sentAt?: string;
  editedAtISO?: string | null;
  id: string;
  authorId: string;
  authorName: string;
  authorInitials: string;
  authorColor: string;
  authorPhoto?: string | null;
  authorCrop?: AvatarCrop | null;
  /** Solo reserva el avatar, sin ocultar contenido ni cabecera del mensaje. */
  authorAvatarLoading?: boolean;
  isCurrentUser?: boolean;
  text: string;
  time: string;
  /** Marca temporal cruda para agrupar mensajes consecutivos por cercanía. */
  timestamp?: number;
  editedAt?: string;
  /** Orden global del servidor; ausente en mensajes locales (pendientes). */
  seq?: number;
  /** Mensaje local en vuelo: se muestra atenuado hasta que llega el `ack`. */
  pending?: boolean;
  /** Conversación directa a la que pertenece (solo DMs). */
  conversationId?: string;
  /** Menciones resueltas por messaging-service, para resaltar el contenido. */
  mentions?: MessageMention[];
  reactions?: MessageReaction[];
  attachment?: MessageAttachment;
}

export interface MessageReaction {
  emoji: string;
  count: number;
  reactedByMe: boolean;
}

/** Página del historial: cursores exclusivos para pedir hacia atrás/adelante. */
export interface MessagePage {
  items: ChatMessage[];
  nextBefore: number | null;
  nextAfter: number | null;
  /** Cursor de cambios de la página; se usa para el catch-up de reconexión. */
  nextChangeSeq?: number | null;
  /** El backend tiene más mensajes después del último de esta página. */
  hasNewer?: boolean;
}

/** Mensaje encontrado por la búsqueda; el canal permite abrirlo desde el resultado. */
export type MessageSearchResult = ChatMessage & {
  channelId: string;
};

/** Página de resultados de búsqueda y total de coincidencias. */
export type MessageSearchPage = {
  items: MessageSearchResult[];
  total: number;
};

/** Resultado de búsqueda dentro de una conversación directa. */
export type DirectMessageSearchResult = ChatMessage & {
  conversationId: string;
};

export type DirectMessageSearchPage = {
  items: DirectMessageSearchResult[];
  total: number;
};

/** Autor de los mensajes del usuario actual (perfil propio para el chat). */
export type MessageAuthor = Pick<
  ChatMessage,
  | 'authorId'
  | 'authorName'
  | 'authorInitials'
  | 'authorColor'
  | 'authorPhoto'
  | 'authorCrop'
> & {authorId: string};

/**
 * Eventos de tiempo real del canal activo. `updated` trae el mensaje editado
 * completo. `resync` llega cuando el delta de reconexión superó el tope del
 * servidor: el ViewModel recarga la página.
 */
export type ChannelMessageEvent =
  | {type: 'created'; message: ChatMessage}
  | {type: 'updated'; message: ChatMessage}
  | {type: 'deleted'; messageId: string}
  | {type: 'reaction'; messageId: string; reaction: MessageReaction}
  | {type: 'resync'};

export function findChannel(
  server: ServerDetail | null,
  channelId: string | null,
): Channel | null {
  if (!server || !channelId) {
    return null;
  }

  for (const category of server.categories) {
    const channel = category.channels.find(c => c.id === channelId);
    if (channel) {
      return channel;
    }
  }

  return null;
}

export function firstChannel(server: ServerDetail): Channel | null {
  const firstCategory = [...server.categories].sort(
    (a, b) => a.index - b.index,
  );
  for (const category of firstCategory) {
    const first = [...category.channels].sort((a, b) => a.index - b.index)[0];
    if (first) return first;
  }
  return null;
}

/**
 * Estado visible de un usuario. Los cuatro primeros son el estado elegido del perfil
 * (`UserProfileState` de user-service); `offline` lo agrega la presencia de Messaging cuando
 * el usuario no está conectado o eligió Invisible.
 */
export type StateStatus =
  'online' | 'idle' | 'hidden' | 'do-not-disturb' | 'offline';

export interface PublicUserSummary {
  /** Estado visual del perfil; la pertenencia al servidor ya se conoce. */
  profileStatus?: 'loading' | 'ready' | 'error';
  name: string;
  initials: string;
  color: string;
  state: StateStatus;
  photo?: string | null;
  avatarCrop?: AvatarCrop | null;
  username?: string;
  description?: string;
  createdAt?: string;
  statusText?: string;
}

export interface DirectMessageConversation extends PublicUserSummary {
  id: string;
  lastMessagePreview?: string;
  unreadCount?: number;
  hasUnread?: boolean;
  lastSeq?: number;
}

export interface ServerMember extends PublicUserSummary {
  id: string;
  joinedAt?: string;
  roles?: string[];
}

/** Usuario baneado en un servidor (`GET /servers/{id}/bans`). */
export interface ServerBan {
  username: string;
  bannedBy: string;
  bannedAt: string;
  reason?: string | null;
}

/** Silencio temporal de un miembro (`GET /servers/{id}/mutes`). */
export interface ServerMute {
  username: string;
  mutedBy: string;
  mutedAt: string;
  mutedUntil: string;
}

/**
 * Acción registrada en el log de auditoría: sanciones de miembros, acciones sobre roles, canales,
 * categorías, servidor, reportes y transferencias de propiedad.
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

/**
 * Página del registro de auditoría: `before` es el `id` de la última entrada ya recibida (cursor)
 * y `limit` la cantidad máxima de entradas (1 a 500; el servidor usa 100 si no se pasa).
 */
export interface AuditLogPage {
  before?: number;
  limit?: number;
}

/** Entrada del registro de auditoría de moderación (`GET /servers/{id}/audit-log`). */
export interface ModerationAuditEntry {
  id: number;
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
  reason: string | null;
  /** Reporte involucrado; nulo si no aplica. */
  reportId: number | null;
  /** Canal involucrado; nulo si no aplica. */
  channelId: string | null;
  /** Categoría involucrada; nula si no aplica. */
  categoryId: string | null;
  /** Mensaje involucrado; nulo si no aplica. */
  messageId: string | null;
  /** Nombre anterior del servidor; nulo si no aplica. */
  oldName: string | null;
  /** Nombre nuevo del servidor; nulo si no aplica. */
  newName: string | null;
  /** Descripción anterior del servidor; nula si no aplica. */
  oldDescription: string | null;
  /** Descripción nueva del servidor; nula si no aplica. */
  newDescription: string | null;
  /** Rol por defecto anterior; nulo si no aplica. */
  oldDefaultRoleId: number | null;
  /** Rol por defecto nuevo; nulo si no aplica. */
  newDefaultRoleId: number | null;
  /** Cantidad de palabras prohibidas; nula si no aplica. */
  wordsCount: number | null;
  /** Estado del reporte; nulo si no aplica. */
  reportStatus: string | null;
  /** Acciones aplicadas al resolver el reporte; nulo si no aplica. */
  actionsTaken: string | null;
  /** Username destino de una transferencia de propiedad; nulo si no aplica. */
  targetUsername: string | null;
}

/** Tipo de contenido reportado en un servidor. */
export type ReportTargetType = 'message' | 'user';

/** Estado de un reporte de moderación. */
export type ReportStatus = 'pending' | 'resolved' | 'dismissed';

/** Reporte de moderación (`GET /servers/{id}/reports`). */
export interface ModerationReport {
  id: number;
  /** Username de quien reportó. */
  reporter: string;
  targetType: ReportTargetType;
  /** Id del mensaje o username del usuario reportado. */
  targetRef: string;
  messageChannelId?: string | null;
  reason: string;
  /** Extracto y autor del mensaje; nulo para reportes de usuario. */
  context: string | null;
  status: ReportStatus;
  createdAt: string;
  /** Username de quien resolvió el reporte. */
  resolvedBy?: string;
  /** Fecha de resolución. */
  resolvedAt?: string;
  /** Acción tomada al resolver (none, message_deleted, user_muted, user_banned, user_kicked). */
  actionTaken?: string;
  /** Detalles adicionales de la acción (JSON string). */
  actionDetails?: string;
}

/**
 * Grupo de reportes agrupados por target (`GET /servers/{id}/reports/grouped`). */
export interface ModerationReportGroup {
  targetType: ReportTargetType;
  /** Id del mensaje o username del usuario reportado. */
  targetRef: string;
  /** Cantidad de reportes pendientes para este target. */
  pendingCount: number;
  /** Cantidad de reportes históricos (resueltos/descartados) para este target. */
  historicalCount: number;
  /** Reportes recientes de este target. */
  recentReports: ModerationReport[];
}

/**
 * Rol del servidor tal como lo expone `GET /servers/{id}/roles`. Solo lo que la
 * lista de members necesita: el nombre es la clave (el backend no repite nombres
 * en un servidor) y `position` define la jerarquía.
 */
export interface ServerRoleRef {
  name: string;
  color: string;
  position: number;
}

/** Banda de la lista de miembros: los conectados que comparten el rol de mayor jerarquía. */
export interface MemberRoleGroup {
  roleName: string;
  /** Color con el que se pinta el encabezado de la banda. */
  roleColor: string;
  members: ServerMember[];
}

/**
 * La lista en el orden en que se muestra: los que no tienen rol propio y una
 * banda por rol de mayor a menor `position`.
 */
export interface MemberGroups {
  /** Solo tienen `@everyone`: cuelgan de "EN LÍNEA". */
  online: ServerMember[];
  /** Bandas de rol de mayor a menor `position`. */
  roles: MemberRoleGroup[];
}

/** `@everyone` está en posición 0: lo tiene todo miembro y no abre banda propia. */
const EVERYONE_POSITION = 0;

/** Nombre del rol base. El backend lo reconoce por nombre y posición (`Role.isEveryoneRole`). */
const EVERYONE_ROLE_NAME = '@everyone';

/**
 * Los roles propios del miembro, resueltos contra el catálogo del servidor. Se descarta
 * `@everyone`: lo tiene todo el mundo y no expresa jerarquía.
 *
 * Los roles se cruzan por nombre porque server-service los devuelve por nombre, igual que en
 * `groupMembersByRole`.
 */
export function ownRoles<T extends ServerRoleRef>(
  member: ServerMember | null | undefined,
  roles: T[],
): T[] {
  return (member?.roles ?? [])
    .map(name => roles.find(role => role.name === name))
    .filter(
      (role): role is T =>
        role !== undefined &&
        !(
          role.name === EVERYONE_ROLE_NAME &&
          role.position === EVERYONE_POSITION
        ),
    );
}

/** Permiso que habilita mencionar a todo el servidor con `@everyone`. */
export const MENTION_EVERYONE_PERMISSION = 'mention_everyone';
/** Permiso que habilita borrar mensajes ajenos (server-service: `Permission`). */
export const MANAGE_MESSAGES_PERMISSION = 'manage_messages';
/** Permiso para agregar o quitar reacciones en mensajes del canal. */
export const ADD_REACTIONS_PERMISSION = 'add_reactions';
/** Permiso que habilita el envío de mensajes (server-service: `Permission`). */
export const SEND_MESSAGES_PERMISSION = 'send_messages';
/** Permiso que habilita conectarse a un canal de voz (server-service: `Permission`). */
export const CONNECT_PERMISSION = 'connect';
/** Permiso que habilita ver el registro de auditoría (server-service: `Permission`). */
export const VIEW_AUDIT_LOG_PERMISSION = 'view_audit_log';
/** Permiso que habilita ver y resolver reportes (server-service: `Permission`). */
export const MANAGE_REPORTS_PERMISSION = 'manage_reports';
/** `administrator` concede el catálogo completo, igual que en server-service. */
export const ADMINISTRATOR_PERMISSION = 'administrator';

/**
 * Si los permisos efectivos de `GET /servers/{id}` habilitan `required`. Replica el corte de
 * `EffectivePermissions.grants` del backend: `administrator` concede todo, y el propietario
 * recibe únicamente ese código, así el owner entra en todas las secciones.
 */
export function grantsPermission(
  myPermissions: string[] | undefined,
  required: string,
): boolean {
  return (
    Boolean(myPermissions?.includes(ADMINISTRATOR_PERMISSION)) ||
    Boolean(myPermissions?.includes(required))
  );
}

/**
 * Permiso que se exige en dos niveles, como `send_messages` para el composer: en el servidor
 * (`myPermissions` del detalle, neto del silencio) y en el canal activo (`myPermissions` del
 * layout agrupado, neto de sus overrides). Sin canal activo alcanza con el del servidor.
 */
export function grantsInChannel(
  serverPermissions: string[] | undefined,
  channel: Pick<Channel, 'myPermissions'> | null | undefined,
  required: string,
): boolean {
  return (
    grantsPermission(serverPermissions, required) &&
    (channel ? grantsPermission(channel.myPermissions, required) : true)
  );
}

export type ServerSettingsTab =
  | 'edit'
  | 'roles'
  | 'members'
  | 'invites'
  | 'bans'
  | 'blocked-words'
  | 'audit-log'
  | 'reports'
  | 'emojis'
  | 'delete';

/**
 * Secciones de los ajustes del servidor que el usuario puede abrir. Es el espejo de lo que el
 * backend exige en cada flujo: editar y borrar servidor es solo del propietario
 * (`UpdateServerService` y `DeleteServerService` comparan `ownerUsername`, no un permiso),
 * roles necesita `manage_roles`, baneos `ban_members`, las palabras prohibidas
 * `manage_messages`, el registro de auditoría `view_audit_log` y los reportes `manage_reports`;
 * miembros, invitaciones y emojis las ve cualquier miembro (en emojis, cargar y eliminar exige
 * además `manage_emojis`).
 */
export function allowedServerSettingsTabs(
  myPermissions: string[],
  isOwner: boolean,
): ServerSettingsTab[] {
  return (
    [
      isOwner && 'edit',
      grantsPermission(myPermissions, 'manage_roles') && 'roles',
      'members',
      'invites',
      grantsPermission(myPermissions, 'ban_members') && 'bans',
      grantsPermission(myPermissions, 'manage_messages') && 'blocked-words',
      grantsPermission(myPermissions, 'view_audit_log') && 'audit-log',
      grantsPermission(myPermissions, 'manage_reports') && 'reports',
      'emojis',
      isOwner && 'delete',
    ] as const
  ).filter(Boolean) as ServerSettingsTab[];
}

export type ChannelSettingsTab = 'edit' | 'permissions' | 'delete';

/**
 * Secciones de los ajustes del canal que el usuario puede abrir: editar y borrar exigen
 * `manage_channels` y la pestaña de sobrescrituras `manage_roles`, que es lo que el backend
 * valida en cada mutación. Un miembro sin ninguno de los dos no tiene nada que hacer en la
 * pantalla.
 */
export function allowedChannelSettingsTabs(
  myPermissions: string[],
): ChannelSettingsTab[] {
  return (
    [
      grantsPermission(myPermissions, 'manage_channels') && 'edit',
      grantsPermission(myPermissions, 'manage_roles') && 'permissions',
      grantsPermission(myPermissions, 'manage_channels') && 'delete',
    ] as const
  ).filter(Boolean) as ChannelSettingsTab[];
}

/**
 * Posición del rol más alto entre los que el miembro tiene asignados; 0 si no tiene roles
 * propios. Es la misma cuenta que hace `MemberHierarchyChecker.highestPosition` en el backend,
 * que es contra lo que responde 403 cuando se toca un rol de arriba.
 */
export function highestRolePosition<T extends ServerRoleRef>(
  member: ServerMember | null | undefined,
  roles: T[],
): number {
  return ownRoles(member, roles).reduce(
    (max, role) => Math.max(max, role.position),
    EVERYONE_POSITION,
  );
}

/**
 * Reparte la lista en "en línea" (los que no tienen rol propio más allá de
 * `@everyone`) y una banda por rol (de mayor a menor `position`, con el
 * encabezado en el color del rol). Un miembro con varios roles aparece una
 * sola vez, bajo el de mayor posición.
 *
 * Los roles se cruzan por nombre porque server-service los devuelve por nombre;
 * un rol que no viene en `roles` (lista vacía si el pedido falló) deja al miembro
 * entre los de "en línea", así la lista nunca queda vacía por un pedido fallido.
 */
export function groupMembersByRole(
  members: ServerMember[],
  roles: ServerRoleRef[] = [],
): MemberGroups {
  const byName = (a: ServerMember, b: ServerMember) =>
    a.name.localeCompare(b.name);

  const roleByName = new Map(roles.map(role => [role.name, role]));
  const online: ServerMember[] = [];
  const byRole = new Map<string, ServerMember[]>();

  for (const member of members) {
    const highest = highestRole(member, roleByName);
    if (!highest) {
      online.push(member);
      continue;
    }
    const bucket = byRole.get(highest.name);
    if (bucket) {
      bucket.push(member);
    } else {
      byRole.set(highest.name, [member]);
    }
  }

  return {
    online: online.sort(byName),
    roles: [...roles]
      .filter(
        role => role.position > EVERYONE_POSITION && byRole.has(role.name),
      )
      // Menor `position` primero: la jerarquía crece con ella.
      .sort((a, b) => a.position - b.position)
      .map(role => ({
        roleName: role.name,
        roleColor: role.color,
        members: (byRole.get(role.name) ?? []).sort(byName),
      })),
  };
}

/** El rol que manda es el de mayor posición entre los asignados al miembro. */
function highestRole(
  member: ServerMember,
  roleByName: Map<string, ServerRoleRef>,
): ServerRoleRef | undefined {
  return (
    member.roles
      ?.map(name => roleByName.get(name))
      .filter(
        (role): role is ServerRoleRef =>
          role !== undefined && role.position > EVERYONE_POSITION,
      )
      // La jerarquía crece con `position`, así que el rol que manda es el último de la lista
      // ascendente, no el primero.
      .sort((a, b) => a.position - b.position)
      .at(-1)
  );
}

/** Aplana los grupos para poder buscar o recorrer miembros sin importar su rol. */
export function flattenMemberGroups(groups: MemberGroups): ServerMember[] {
  return [...groups.online, ...groups.roles.flatMap(group => group.members)];
}
