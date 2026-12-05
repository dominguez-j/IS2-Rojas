/**
 * Centralized API endpoints.
 * Single source of truth for all gateway routes.
 * Update here when backend routes change.
 */

const PREFIX = `/api/v1`;

// Base path constants to avoid repetition and typos
export const BASE = {
  AUTH: `${PREFIX}/auth`,
  USERS: `${PREFIX}/users`,
  SERVERS: `${PREFIX}/servers`,
  VOICE: `${PREFIX}/voice`,
  MESSAGING: `${PREFIX}/channels`,
  POINTS: `${PREFIX}/points`,
} as const;

// Helper to build paths with encoded params
const enc = (value: string) => encodeURIComponent(value);

// Pre-composed path builders for server-scoped resources
const serverPath = (serverId: string, ...segments: string[]) =>
  segments.length > 0
    ? `${BASE.SERVERS}/${enc(serverId)}/${segments.join('/')}`
    : `${BASE.SERVERS}/${enc(serverId)}`;

const deviceAuth = `${BASE.AUTH}/device`;
const deviceAccounts = `${deviceAuth}/accounts`;
const deviceLogin = (method: string, expectedUsername?: string) =>
  `${deviceAccounts}/${method}${expectedUsername ? `?expectedUsername=${enc(expectedUsername)}` : ''}`;

export const Endpoints = {
  attachments: {
    download: (uploadId: string) =>
      `${PREFIX}/attachments/${enc(uploadId)}/download`,
  },
  notifications: {
    destination: (id: string) =>
      `${PREFIX}/notifications/destinations/${enc(id)}`,
    association: (id: string) =>
      `${PREFIX}/notifications/destinations/${enc(id)}/association`,
    mute: (scope: 'channel' | 'server' | 'user', id: string) =>
      `${PREFIX}/notifications/mutes/${scope}/${enc(id)}`,
    installation: (id: string) =>
      `${PREFIX}/notifications/installations/${enc(id)}`,
  },
  // Auth
  auth: {
    login: `${BASE.AUTH}/login`,
    refresh: `${BASE.AUTH}/refresh`,
    logout: `${BASE.AUTH}/logout`,
    google: `${BASE.AUTH}/google`,
    pinLogin: `${BASE.AUTH}/pin`,
    /** Segundo paso del login cuando la cuenta tiene 2FA activo. */
    twoFactor: `${BASE.AUTH}/two-factor`,
  },

  deviceAuth: {
    create: deviceAuth,
    accounts: deviceAccounts,
    login: (expectedUsername?: string) =>
      deviceLogin('login', expectedUsername),
    google: (expectedUsername?: string) =>
      deviceLogin('google', expectedUsername),
    pin: (expectedUsername?: string) => deviceLogin('pin', expectedUsername),
    twoFactor: `${deviceAccounts}/two-factor`,
    refresh: (username: string) => `${deviceAccounts}/${enc(username)}/refresh`,
    remove: (username: string) => `${deviceAccounts}/${enc(username)}`,
  },

  // Users
  users: {
    register: `${BASE.USERS}`,
    forgotPassword: `${BASE.USERS}/password-recovery-requests`,
    recoverPassword: `${BASE.USERS}/password-resets`,
    profile: (username: string) => `${BASE.USERS}/profiles/${enc(username)}`,
    avatar: (username: string) =>
      `${BASE.USERS}/profiles/${enc(username)}/avatar`,
    avatarAttempt: (username: string, uploadId: string) =>
      `${BASE.USERS}/profiles/${enc(username)}/avatar/attempts/${enc(uploadId)}`,
    /** Miniatura liviana para listas y mensajes; la URL firmada es efímera. */
    avatarThumbnail: (username: string) =>
      `${BASE.USERS}/profiles/${enc(username)}/avatar/thumbnail`,
    devicePins: `${BASE.USERS}/me/device-pins`,
    /** `GET` bloqueados, `PUT`/`DELETE` un username para bloquear/desbloquear. */
    blocks: `${BASE.USERS}/me/blocks`,
    block: (username: string) => `${BASE.USERS}/me/blocks/${enc(username)}`,
    /** `GET` estado y `DELETE` (con la contraseña) para desactivar el 2FA. */
    twoFactor: `${BASE.USERS}/me/two-factor`,
    twoFactorSetup: `${BASE.USERS}/me/two-factor/setup`,
    twoFactorConfirmation: `${BASE.USERS}/me/two-factor/confirmation`,
    twoFactorRecoveryCodes: `${BASE.USERS}/me/two-factor/recovery-codes`,
  },

  // Messaging
  messaging: {
    /** Historial paginado del canal (`GET /api/v1/channels/{id}/messages`). */
    channelMessages: (channelId: string) =>
      `${BASE.MESSAGING}/${enc(channelId)}/messages`,
    /** Búsqueda de mensajes en los canales visibles de un servidor. */
    searchMessages: (
      serverId: string,
      query: string,
      author?: string,
      limit?: number,
      offset?: number,
    ) => {
      const params = [
        `serverId=${enc(serverId)}`,
        `q=${enc(query)}`,
        ...(author ? [`author=${enc(author)}`] : []),
        ...(limit !== undefined ? [`limit=${limit}`] : []),
        ...(offset !== undefined ? [`offset=${offset}`] : []),
      ];
      return `${BASE.MESSAGING}/search?${params.join('&')}`;
    },
    /** Posición de lectura del usuario en todos los canales de texto que ve. */
    readStates: `${BASE.MESSAGING}/read-states`,
    /** `PUT`: marca leídos todos los canales que el usuario ve en el servidor. */
    serverReadStates: (serverId: string) =>
      `${BASE.MESSAGING}/read-states?serverId=${enc(serverId)}`,
    /** `PUT {lastReadSeq}`: marca el canal leído hasta ese mensaje. */
    channelReadState: (channelId: string) =>
      `${BASE.MESSAGING}/${enc(channelId)}/read-state`,
    /** Conversaciones directas del usuario (messaging-service). */
    conversations: `${PREFIX}/conversations`,
    conversationMessages: (conversationId: string) =>
      `${PREFIX}/conversations/${enc(conversationId)}/messages`,
    /** Búsqueda de mensajes dentro de una conversación directa. */
    conversationSearch: (conversationId: string) =>
      `${PREFIX}/conversations/${enc(conversationId)}/messages/search`,
    conversationReadState: (conversationId: string) =>
      `${PREFIX}/conversations/${enc(conversationId)}/read-state`,
    /** WebSocket de eventos en vivo; el access token viaja en el query string. */
    websocket: `${PREFIX}/ws`,
  },

  // Points (payments-service)
  points: {
    packages: `${BASE.POINTS}/packages`,
    balance: `${BASE.POINTS}/balance`,
    history: `${BASE.POINTS}/history`,
    /** `POST {packageId}` con `Idempotency-Key`: devuelve el `checkoutUrl` de Mercado Pago. */
    purchases: `${BASE.POINTS}/purchases`,
    purchase: (purchaseId: string) =>
      `${BASE.POINTS}/purchases/${enc(purchaseId)}`,
    /** `POST`: reembolsa el total de la compra; responde la compra con su estado resultante. */
    refund: (purchaseId: string) =>
      `${BASE.POINTS}/purchases/${enc(purchaseId)}/refund`,
  },

  // Servers
  servers: {
    myServers: `${BASE.SERVERS}/`,
    create: `${BASE.SERVERS}/`,
    detail: (serverId: string) => serverPath(serverId),
    update: (serverId: string) => serverPath(serverId),
    delete: (serverId: string) => serverPath(serverId),
    members: (serverId: string) => serverPath(serverId, 'members'),
    /** Miembros del servidor filtrados por rol: `?roleId=` (server-service). */
    membersByRole: (serverId: string, roleId: number) =>
      `${serverPath(serverId, 'members')}?roleId=${roleId}`,
    roles: (serverId: string) => serverPath(serverId, 'roles'),
    role: (serverId: string, roleId: number) =>
      serverPath(serverId, 'roles', String(roleId)),
    memberRole: (serverId: string, username: string, roleId: number) =>
      serverPath(serverId, 'members', enc(username), 'roles', String(roleId)),
    /** Expulsar a un miembro, sin impedirle volver (server-service). */
    kickMember: (serverId: string, username: string) =>
      serverPath(serverId, 'members', enc(username)),
    /** El usuario autenticado abandona el servidor (server-service). */
    leave: (serverId: string) => serverPath(serverId, 'members', 'me'),
    /** `POST`: el username va en el body, por eso la ruta no lo lleva. */
    bans: (serverId: string) => serverPath(serverId, 'bans'),
    /** Levantar un ban (server-service). */
    unbanMember: (serverId: string, username: string) =>
      serverPath(serverId, 'bans', enc(username)),
    /** `GET` silencios vigentes y `POST` para silenciar (server-service). */
    mutes: (serverId: string) => serverPath(serverId, 'mutes'),
    /** Levantar un silencio antes de que venza (server-service). */
    unmuteMember: (serverId: string, username: string) =>
      serverPath(serverId, 'mutes', enc(username)),
    /** `GET` y `PUT` palabras prohibidas del servidor (server-service). */
    blockedWords: (serverId: string) => serverPath(serverId, 'blocked-words'),
    /**
     * `GET` registro de auditoría de moderación del servidor (server-service), paginado por
     * cursor: `before` es el `entryId` de la última entrada de la página anterior.
     */
    auditLog: (serverId: string, page?: {before?: number; limit?: number}) => {
      const params: string[] = [];
      if (page?.before !== undefined) params.push(`before=${page.before}`);
      if (page?.limit !== undefined) params.push(`limit=${page.limit}`);
      const path = serverPath(serverId, 'audit-log');
      return params.length > 0 ? `${path}?${params.join('&')}` : path;
    },
    /** `GET` reportes y `POST` para reportar un mensaje o usuario (server-service). */
    reports: (serverId: string) => serverPath(serverId, 'reports'),
    /** `PATCH` resolver/descartar un reporte (server-service). */
    report: (serverId: string, reportId: number) =>
      serverPath(serverId, 'reports', String(reportId)),
    /** `GET` el catálogo y `POST` para reservar uno y obtener la URL firmada de su archivo. */
    emojis: (serverId: string) => serverPath(serverId, 'emojis'),
    emoji: (serverId: string, emojiId: string) =>
      serverPath(serverId, 'emojis', enc(emojiId)),
    /** `GET`: íconos vigentes de los servidores del usuario, con la miniatura firmada. */
    icons: `${BASE.SERVERS}/icons`,
    /** `GET` el ícono vigente (204 sin ícono), `PATCH` su recorte y `DELETE` para quitarlo. */
    icon: (serverId: string) => serverPath(serverId, 'icon'),
    /** `POST`: reserva un intento de carga y firma la subida del archivo. */
    iconUploads: (serverId: string) => serverPath(serverId, 'icon', 'uploads'),
    /** `GET`: estado de validación de un intento de carga. */
    iconUpload: (serverId: string, uploadId: string) =>
      serverPath(serverId, 'icon', 'uploads', enc(uploadId)),
    categories: (serverId: string) => serverPath(serverId, 'categories'),
    channels: (serverId: string) => serverPath(serverId, 'channels'),
    invitations: (serverId: string) => serverPath(serverId, 'invitations'),
    invitation: (serverId: string, invitationId: string) =>
      serverPath(serverId, 'invitations', enc(invitationId)),
    createCategory: `${BASE.SERVERS}/categories`,
    createChannel: `${BASE.SERVERS}/channels`,
    deleteChannel: (channelId: string) =>
      `${BASE.SERVERS}/channels/${enc(channelId)}`,
    updateChannel: (channelId: string) =>
      `${BASE.SERVERS}/channels/${enc(channelId)}`,
    ownershipTransfers: (serverId: string) =>
      serverPath(serverId, 'ownership-transfers'),
    receivedOwnershipTransfers: `${BASE.SERVERS}/users/me/ownership-transfers`,
    acceptOwnershipTransfer: (transferId: string) =>
      `${BASE.SERVERS}/ownership-transfers/${enc(transferId)}/accept`,
    rejectOwnershipTransfer: (transferId: string) =>
      `${BASE.SERVERS}/ownership-transfers/${enc(transferId)}/reject`,
    assignChannelCategory: (channelId: string) =>
      `${BASE.SERVERS}/channels/${enc(channelId)}/category`,
    /** Sobrescribir permisos de un rol en un canal específico. */
    overrideChannelRolePermissions: (channelId: string, roleId: number) =>
      `${BASE.SERVERS}/channels/${enc(channelId)}/roles/${roleId}/permissions`,
    updateCategory: (categoryId: string) =>
      `${BASE.SERVERS}/categories/${enc(categoryId)}`,
    deleteCategory: (categoryId: string) =>
      `${BASE.SERVERS}/categories/${enc(categoryId)}`,
    /** `GET`: layout completo del servidor (categorías + canales ordenados). */
    channelLayout: (serverId: string) =>
      serverPath(serverId, 'channels', 'grouped'),
    createInvitation: (serverId: string) => serverPath(serverId, 'invitations'),
    joinByInvitation: (token: string) =>
      `${BASE.SERVERS}/invitations/${enc(token)}/join`,
  },

  // Voice (voice-service)
  voice: {
    /** `POST`: URL de LiveKit y token para entrar a un canal de voz. */
    joinToken: (serverId: string, channelId: string) =>
      `${BASE.VOICE}/servers/${enc(serverId)}/channels/${enc(channelId)}/token`,
    /** `GET`: participantes conectados a cada canal de voz del servidor. */
    participants: (serverId: string) =>
      `${BASE.VOICE}/servers/${enc(serverId)}/participants`,
    /** `POST`: inicia una llamada privada 1:1 en una conversación directa. */
    calls: `${BASE.VOICE}/calls`,
    /** `GET`: llamadas privadas entrantes que están sonando para el usuario. */
    incomingCalls: `${BASE.VOICE}/calls/incoming`,
    /** `GET`: llamada privada en curso del usuario; responde 204 si no hay ninguna. */
    currentCall: `${BASE.VOICE}/calls/current`,
    /** `GET`: estado de una llamada privada. */
    call: (callId: string) => `${BASE.VOICE}/calls/${enc(callId)}`,
    /** `POST`: acepta una llamada entrante y devuelve el acceso a su sala. */
    acceptCall: (callId: string) => `${BASE.VOICE}/calls/${enc(callId)}/accept`,
    /** `POST`: rechaza una llamada entrante. */
    rejectCall: (callId: string) => `${BASE.VOICE}/calls/${enc(callId)}/reject`,
    /** `POST`: termina una llamada privada (idempotente en el servidor). */
    endCall: (callId: string) => `${BASE.VOICE}/calls/${enc(callId)}/end`,
  },
} as const;

// Type-safe endpoint keys for autocomplete
export type EndpointKey = keyof typeof Endpoints;
export type AuthEndpointKey = keyof typeof Endpoints.auth;
export type UsersEndpointKey = keyof typeof Endpoints.users;
export type ServersEndpointKey = keyof typeof Endpoints.servers;
export type MessagingEndpointKey = keyof typeof Endpoints.messaging;
