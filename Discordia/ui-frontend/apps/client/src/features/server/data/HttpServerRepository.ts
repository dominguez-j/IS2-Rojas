import type {ServerListCacheAccess} from '../model/ServerListDirectory';
import type {
  ServerChannelsCacheAccess,
  ChannelDirectory,
} from '../model/ChannelDirectory';
import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  AttachmentSendAttempt,
  AttachmentSendResult,
  BanMemberRequest,
  CategoryResponse,
  ChannelResponse,
  ChannelWithPermissionsResponse,
  CreateReportRequest,
  ModerationAuditEntryResponse,
  MuteMemberRequest,
  ResolveReportRequest,
  ServerBanResponse,
  ServerBlockedWordsResponse,
  ServerChannelsResponse,
  ServerDetailResponse,
  ServerMemberResponse,
  ServerMuteResponse,
  ServerReportResponse,
  ServerResponse,
  UpdateBlockedWordsRequest,
  UserProfileResponse,
  UserProfile,
} from '@discordia/contracts';
import {
  isMemberHierarchyViolation,
  isReportAlreadyPending,
  mapUserProfileStateToState,
  DEFAULT_AVATAR_FALLBACK_COLOR,
} from '@discordia/contracts';

import type {
  ServerMembersCacheAccess,
  CachedServerMember,
} from '../../../shared/cache/ServerMembersCache';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import {
  LeaveServerError,
  MemberModerationError,
  ReportAlreadyPendingError,
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';
import type {
  Channel,
  ChannelCategory,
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
} from '../model/ServerModel';
import type {
  ServerRepository,
  ServerMessageRepository,
  UpdateCategoryInput,
  UpdateServerInput,
} from '../model/ServerRepository';
import {
  DEFAULT_CHANNEL_CATEGORY_ID,
  withChannelIndexes,
} from '../model/ChannelLayout';

/**
 * Mensajes propios para los estados que server-service documenta en expulsar,
 * banear y levantar ban. No cubre todos los estados: lo que no está acá se
 * propaga como `ApiError` y la vista lo resuelve con un mensaje genérico.
 *
 * `hierarchy` va aparte porque comparte el 403 con `forbidden`: el `type` del
 * `ProblemDetail` dice cuál de los dos es. Sin esa distinción una negativa por
 * jerarquía se muestra como si fuera falta de permiso.
 */
type ModerationFailures = Partial<
  Record<
    | 'forbidden'
    | 'hierarchy'
    | 'notFound'
    | 'conflict'
    | 'badGateway'
    | 'unavailable',
    string
  >
>;

function toModerationError(
  error: unknown,
  failures: ModerationFailures,
): unknown {
  if (!(error instanceof ApiError)) {
    return error;
  }

  let message: string | undefined;
  if (error.status === 403) {
    message = isMemberHierarchyViolation(error.body)
      ? failures.hierarchy
      : failures.forbidden;
  } else if (error.status === 404) {
    message = failures.notFound;
  } else if (error.status === 409) {
    message = failures.conflict;
  } else if (error.status === 502) {
    message = failures.badGateway;
  } else if (error.status === 503) {
    message = failures.unavailable;
  }

  return message ? new MemberModerationError(message) : error;
}

const KICK_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para expulsar miembros de este servidor.',
  hierarchy: 'No podés expulsar a alguien con un rol igual o superior al tuyo.',
  notFound: 'Ese usuario ya no es miembro del servidor.',
  conflict: 'El propietario del servidor no puede ser expulsado.',
};

const BAN_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para banear usuarios en este servidor.',
  hierarchy: 'No podés banear a alguien con un rol igual o superior al tuyo.',
  notFound: 'Ese usuario no es miembro del servidor.',
  conflict: 'Ese usuario ya está baneado o es el propietario del servidor.',
};

const UNBAN_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para levantar bans en este servidor.',
  notFound: 'Ese usuario no está baneado en este servidor.',
};

const LIST_BANS_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para ver los baneos de este servidor.',
  notFound: 'No existe ese servidor.',
};

const MUTE_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para silenciar miembros de este servidor.',
  notFound: 'Ese usuario no es miembro del servidor.',
  conflict: 'El propietario del servidor no puede ser silenciado.',
};

const UNMUTE_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para levantar silencios en este servidor.',
  notFound: 'Ese usuario no está silenciado en este servidor.',
};

const LIST_MUTES_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para ver los silencios de este servidor.',
  notFound: 'No existe ese servidor.',
};

const BLOCKED_WORDS_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para administrar las palabras prohibidas.',
  notFound: 'No existe ese servidor.',
};

const AUDIT_LOG_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para ver el registro de auditoría.',
  notFound: 'No existe ese servidor.',
  unavailable:
    'El registro de auditoría no está disponible en este momento. Intentá de nuevo más tarde.',
};

const REPORT_FAILURES: ModerationFailures = {
  forbidden: 'No podés reportar contenido de este servidor.',
  notFound: 'No existe ese servidor o ese usuario.',
};

const LIST_REPORTS_FAILURES: ModerationFailures = {
  forbidden: 'No tenés permiso para ver los reportes de este servidor.',
  notFound: 'No existe ese servidor.',
};

// Resolver con acciones es todo o nada: si una sanción o el borrado fallan, el back no aplica
// ninguna y el reporte sigue pendiente. Los mensajes lo dicen para que el moderador reintente.
const RESOLVE_REPORTS_FAILURES: ModerationFailures = {
  forbidden:
    'No tenés permiso para resolver reportes o para aplicar la sanción elegida en este servidor.',
  hierarchy:
    'No podés sancionar a alguien con un rol igual o superior al tuyo. El reporte sigue pendiente.',
  notFound: 'No existe ese servidor o ese reporte.',
  badGateway:
    'No se pudo borrar el mensaje y no se aplicó ninguna acción. El reporte sigue pendiente; intentá de nuevo.',
};

const SERVER_COLORS = [
  '#8B5CF6',
  '#3B82F6',
  '#EC4899',
  '#F59E0B',
  '#10B981',
  '#EF4444',
  '#06B6D4',
] as const;

/** Iniciales para el ícono: "Devs Club" → "DC", "backend" → "BA". */
export function serverInitials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);

  if (words.length === 0) {
    return '?';
  }

  if (words.length === 1) {
    return words[0]!.slice(0, 2).toUpperCase();
  }

  return (words[0]![0]! + words[1]![0]!).toUpperCase();
}

/** Color estable por servidor: el mismo id siempre da el mismo color. */
export function serverColor(serverId: string): string {
  let hash = 0;
  for (let i = 0; i < serverId.length; i++) {
    hash = (hash * 31 + serverId.charCodeAt(i)) >>> 0;
  }
  return SERVER_COLORS[hash % SERVER_COLORS.length]!;
}

export function toServerBan(response: ServerBanResponse): ServerBan {
  return {
    username: response.username,
    bannedBy: response.bannedBy,
    bannedAt: response.bannedAt,
    ...(response.reason !== undefined ? {reason: response.reason} : {}),
  };
}

export function toServerMute(response: ServerMuteResponse): ServerMute {
  return {
    username: response.username,
    mutedBy: response.mutedBy,
    mutedAt: response.mutedAt,
    mutedUntil: response.mutedUntil,
  };
}

export function toModerationAuditEntry(
  response: ModerationAuditEntryResponse,
): ModerationAuditEntry {
  return {
    id: response.entryId,
    action: response.action,
    actor: response.actor,
    target: response.target,
    roleName: response.roleName,
    createdAt: response.createdAt,
    reason: response.reason ?? null,
    reportId: response.reportId ?? null,
    channelId: response.channelId ?? null,
    categoryId: response.categoryId ?? null,
    messageId: response.messageId ?? null,
    oldName: response.oldName ?? null,
    newName: response.newName ?? null,
    oldDescription: response.oldDescription ?? null,
    newDescription: response.newDescription ?? null,
    oldDefaultRoleId: response.oldDefaultRoleId ?? null,
    newDefaultRoleId: response.newDefaultRoleId ?? null,
    wordsCount: response.wordsCount ?? null,
    reportStatus: response.reportStatus ?? null,
    actionsTaken: response.actionsTaken ?? null,
    targetUsername: response.targetUsername ?? null,
  };
}

interface ExtendedServerReportResponse extends ServerReportResponse {
  resolvedBy?: string;
  resolvedAt?: string;
  actionTaken?: string;
  actionDetails?: string;
}

export function toServerReport(
  response: ServerReportResponse,
): ModerationReport {
  const ext = response as ExtendedServerReportResponse;
  return {
    id: response.reportId,
    reporter: response.reporter,
    targetType: response.targetType,
    targetRef: response.targetRef,
    reason: response.reason,
    context: response.context,
    status: response.status,
    createdAt: response.createdAt,
    ...(response.messageChannelId != null
      ? {messageChannelId: response.messageChannelId}
      : {}),
    ...(ext.resolvedBy !== undefined ? {resolvedBy: ext.resolvedBy} : {}),
    ...(ext.resolvedAt !== undefined ? {resolvedAt: ext.resolvedAt} : {}),
    ...(ext.actionTaken !== undefined ? {actionTaken: ext.actionTaken} : {}),
    ...(ext.actionDetails !== undefined
      ? {actionDetails: ext.actionDetails}
      : {}),
  };
}

// Tipo temporal para el endpoint grouped (hasta que se defina en @discordia/contracts)
interface ServerReportGroupResponse {
  targetType: string;
  targetRef: string;
  pendingCount: number;
  historicalCount: number;
  recentReports: ServerReportResponse[];
}

export function toServerReportGroup(
  response: ServerReportGroupResponse,
): ModerationReportGroup {
  return {
    targetType: response.targetType as ReportTargetType,
    targetRef: response.targetRef,
    pendingCount: response.pendingCount,
    historicalCount: response.historicalCount,
    recentReports: response.recentReports.map(toServerReport),
  };
}

export function toServerSummary(response: ServerResponse): ServerSummary {
  return {
    id: response.serverId,
    name: response.name,
    label: serverInitials(response.name),
    color: serverColor(response.serverId),
    defaultRoleId: response.defaultRoleId,
    ownerUsername: response.ownerUsername,
  };
}

export function toChannel(response: ChannelResponse): Channel {
  return {
    id: response.channelId,
    name: response.name,
    kind: response.type === 'VOICE' ? 'voice' : 'text',
    index: response.position,
    ...(response.topic ? {topic: response.topic} : {}),
  };
}

/**
 * Canal del layout agrupado: los permisos del viewer viajan en la respuesta, y el
 * composer los usa para bloquearse sin pedir autorización canal por canal.
 */
export function toChannelWithPermissions(
  response: ChannelWithPermissionsResponse,
): Channel {
  return {
    ...toChannel(response.channel),
    ...(response.myPermissions ? {myPermissions: response.myPermissions} : {}),
  };
}

/**
 * Arma las categorías del sidebar a partir de `GET /servers/{id}/categories` y
 * `GET /servers/{id}/channels`. Las categorías se ordenan por `position` y los
 * canales sin categoría (o con una desconocida) caen en la sección "Sin categoría".
 */
export function toChannelCategories(
  channels: ChannelResponse[],
  categories: CategoryResponse[] = [],
): ChannelCategory[] {
  const orderedCategories = [...categories].sort(
    (a, b) => a.position - b.position,
  );
  const result: ChannelCategory[] = [
    {
      id: DEFAULT_CHANNEL_CATEGORY_ID,
      title: 'Sin categoría',
      index: 0,
      channels: [],
    },
    ...orderedCategories.map((category, index) => ({
      id: category.categoryId,
      title: category.name,
      index: index + 1,
      channels: [] as Channel[],
    })),
  ];
  const categoryById = new Map(result.map(category => [category.id, category]));

  for (const response of channels) {
    const category = response.categoryId
      ? categoryById.get(response.categoryId)
      : undefined;
    const target = category ?? result[0]!;
    target.channels.push({...toChannel(response), index: response.position});
  }

  for (const category of result) {
    category.channels.sort((a, b) => a.index - b.index);
  }

  return result;
}

/**
 * Servidores, canales y miembros reales desde el gateway. La mensajería se
 * delega en un `ServerMessageRepository` (historial HTTP + eventos WebSocket);
 * lo que todavía no tiene endpoint (editar/eliminar y MD) lo resuelve la
 * implementación mock de ese repository.
 */
export class HttpServerRepository implements ServerRepository {
  constructor(
    private readonly client: ApiClient,
    private readonly messages: ServerMessageRepository,
    private readonly ownUsername?: string | null,
    private readonly publicProfiles?: PublicProfileRepository | null,
    private readonly membersCache?: ServerMembersCacheAccess | null,
    private readonly channelsCache?: ServerChannelsCacheAccess | null,
    private readonly serversCache?: ServerListCacheAccess | null,
  ) {
    if (!channelsCache) this.channelDirectory = undefined;
  }

  channelDirectory: ((serverId: string) => ChannelDirectory) | undefined =
    serverId => {
      if (!this.channelsCache)
        throw new Error('Caché de canales no compuesta.');
      return this.channelsCache.forServer(serverId, () =>
        this.getServerDetail(serverId),
      );
    };

  serverDirectory() {
    return this.serversCache?.directory(() => this.listServers());
  }

  async listServers(): Promise<ServerSummary[]> {
    try {
      const servers = await this.client.request<ServerResponse[]>(
        Endpoints.servers.myServers,
        {auth: true},
      );
      return servers.map(toServerSummary);
    } catch (error) {
      if (error instanceof ApiError && error.status === 403)
        throw new ServerAccessDeniedError();
      if (error instanceof ApiError && error.status === 404)
        throw new ServerNotFoundError();
      throw error;
    }
  }

  async updateServer(
    serverId: string,
    input: UpdateServerInput,
  ): Promise<ServerSummary> {
    try {
      const server = await this.client.request<ServerResponse>(
        Endpoints.servers.update(serverId),
        {method: 'PATCH', body: input, auth: true},
      );
      return toServerSummary(server);
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async deleteServer(serverId: string): Promise<void> {
    try {
      await this.client.request<void>(Endpoints.servers.delete(serverId), {
        method: 'DELETE',
        auth: true,
      });
      void this.serversCache?.remove(serverId).catch(() => undefined);
      await this.membersCache?.remove(serverId).catch(() => undefined);
      await this.channelsCache?.remove(serverId).catch(() => undefined);
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async deleteCategory(categoryId: string): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.deleteCategory(categoryId),
        {method: 'DELETE', auth: true},
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async updateCategory(
    categoryId: string,
    input: UpdateCategoryInput,
  ): Promise<{id: string; name: string}> {
    try {
      const body = {
        ...(input.name !== undefined ? {name: input.name} : {}),
      };
      const response = await this.client.request<CategoryResponse>(
        Endpoints.servers.updateCategory(categoryId),
        {method: 'PATCH', body, auth: true},
      );
      return {id: response.categoryId, name: response.name};
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async moveChannelToCategory(
    channelId: string,
    categoryId: string | null,
    position: number,
  ): Promise<void> {
    try {
      await this.client.request<ChannelResponse>(
        Endpoints.servers.assignChannelCategory(channelId),
        {method: 'PUT', body: {categoryId, position}, auth: true},
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async reorderCategory(categoryId: string, position: number): Promise<void> {
    try {
      await this.client.request<CategoryResponse>(
        Endpoints.servers.updateCategory(categoryId),
        {method: 'PATCH', body: {position}, auth: true},
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new ServerAccessDeniedError();
      }
      throw error;
    }
  }

  async getServerDetail(serverId: string): Promise<ServerDetail> {
    const id = encodeURIComponent(serverId);
    let server: ServerDetailResponse;
    let layout: ServerChannelsResponse;
    try {
      [server, layout] = await Promise.all([
        this.client.request<ServerDetailResponse>(
          Endpoints.servers.detail(id),
          {auth: true},
        ),
        this.client.request<ServerChannelsResponse>(
          Endpoints.servers.channelLayout(id),
          {
            auth: true,
          },
        ),
      ]);
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        if (error.status === 404) throw new ServerNotFoundError();
        throw new ServerAccessDeniedError();
      }
      throw error;
    }

    const sortedCategories = [...layout.categories].sort(
      (a, b) => a.category.position - b.category.position,
    );

    const categories: ChannelCategory[] = sortedCategories.map(
      ({category, channels}) => ({
        id: category.categoryId,
        title: category.name,
        index: category.position + 1,
        channels: channels.map(toChannelWithPermissions),
      }),
    );

    const detail: ServerDetail = {
      ...toServerSummary(server),
      name: server.name,
      description: server.description ?? undefined,
      myPermissions: server.myPermissions ?? [],
      categories: withChannelIndexes([
        {
          id: DEFAULT_CHANNEL_CATEGORY_ID,
          title: 'Sin categoría',
          index: 0,
          channels: layout.uncategorized.map(toChannelWithPermissions),
        },
        ...categories,
      ]),
    };

    this.messages.associateServer?.(
      serverId,
      detail.categories.flatMap(category =>
        category.channels.map(channel => channel.id),
      ),
    );
    return detail;
  }

  memberDirectory(serverId: string) {
    return this.membersCache?.directory?.(
      serverId,
      async () => {
        try {
          return await this.client.request<ServerMemberResponse[]>(
            Endpoints.servers.members(serverId),
            {auth: true},
          );
        } catch (error) {
          if (error instanceof ApiError && error.status === 403)
            throw new ServerAccessDeniedError();
          if (error instanceof ApiError && error.status === 404)
            throw new ServerNotFoundError();
          throw error;
        }
      },
      error =>
        error instanceof ServerAccessDeniedError ||
        error instanceof ServerNotFoundError,
    );
  }

  async getCachedServerMembers(
    serverId: string,
    ownProfile?: UserProfile | null,
  ): Promise<ServerMember[] | null> {
    const members = await this.membersCache?.get(serverId).catch(() => null);
    return members ? this.projectMembers(members, ownProfile, false) : null;
  }

  async listServerMembers(
    serverId: string,
    ownProfile?: UserProfile | null,
  ): Promise<ServerMember[]> {
    let members: ServerMemberResponse[];
    try {
      members = await this.client.request<ServerMemberResponse[]>(
        Endpoints.servers.members(serverId),
        {auth: true},
      );
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        await this.membersCache?.remove(serverId).catch(() => undefined);
        await this.channelsCache?.remove(serverId).catch(() => undefined);
        if (error.status === 404) throw new ServerNotFoundError();
        throw new ServerAccessDeniedError(
          'No tenés acceso a los miembros de este servidor.',
        );
      }
      throw error;
    }
    await this.membersCache?.save(serverId, members).catch(() => undefined);
    return this.projectMembers(members, ownProfile, true);
  }

  private async projectMembers(
    members: CachedServerMember[],
    ownProfile: UserProfile | null | undefined,
    refresh: boolean,
  ): Promise<ServerMember[]> {
    if (members.length === 0) return [];
    // El endpoint de members devuelve `username` y los roles por nombre. Los
    // datos livianos salen del catálogo público (caché + perfil + miniatura);
    // nunca se pide el avatar completo para una lista.
    type Lookup = {
      username: string;
      roles: string[];
      joinedAt?: string;
    } & (
      | {kind: 'own'}
      | {kind: 'summary'; summary: CachedPublicProfile}
      | {kind: 'profile'; profile: UserProfileResponse}
      | {kind: 'missing'}
    );

    const lookups = await Promise.all(
      members.map(async (member): Promise<Lookup> => {
        const base = {
          username: member.username,
          roles: member.roles ?? [],
          joinedAt: member.joinedAt,
        };
        if (
          (this.ownUsername ?? ownProfile?.username)?.toLowerCase() ===
          member.username.toLowerCase()
        ) {
          return {...base, kind: 'own'};
        }
        if (this.publicProfiles) {
          try {
            const summary =
              this.publicProfiles.summaryFor?.(member.username)?.store?.value
                .value ??
              (await this.publicProfiles.getCachedProfile(member.username));
            return summary
              ? {...base, kind: 'summary', summary}
              : {...base, kind: 'missing'};
          } catch {
            return {...base, kind: 'missing'};
          }
        }
        if (!refresh) return {...base, kind: 'missing'};
        try {
          return {
            ...base,
            kind: 'profile',
            profile: await this.client.request<UserProfileResponse>(
              Endpoints.users.profile(member.username),
              {auth: true},
            ),
          };
        } catch {
          return {...base, kind: 'missing'};
        }
      }),
    );

    if (this.publicProfiles && refresh) {
      const others = members.filter(
        member =>
          !ownProfile ||
          member.username.toLowerCase() !== ownProfile.username.toLowerCase(),
      );
      void this.publicProfiles
        .refreshSummaries(others.map(member => member.username))
        .catch(() => undefined);
    }
    return lookups.map(({username, roles, joinedAt, ...lookup}) => {
      if (
        ownProfile &&
        username.toLowerCase() === ownProfile.username.toLowerCase()
      ) {
        return {
          id: ownProfile.profileId,
          name: ownProfile.alias,
          initials: ownProfile.alias.trim().slice(0, 1).toUpperCase(),
          color: ownProfile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
          username,
          photo: ownProfile.photo || null,
          ...(ownProfile.avatarCrop ? {avatarCrop: ownProfile.avatarCrop} : {}),
          state: ownProfile.state,
          description: ownProfile.description,
          createdAt: ownProfile.createdAt,
          statusText: ownProfile.statusText,
          joinedAt,
          roles,
        };
      }
      if (lookup.kind === 'summary') {
        const summary = lookup.summary;
        return {
          id: summary.profileId || username,
          name: summary.alias || username,
          initials: (summary.alias || username)
            .trim()
            .slice(0, 1)
            .toUpperCase(),
          color: summary.fallbackColor,
          username,
          photo: summary.thumbnailUri,
          ...(summary.avatarCrop ? {avatarCrop: summary.avatarCrop} : {}),
          state: summary.state,
          description: summary.description || undefined,
          createdAt: summary.createdAt || undefined,
          statusText: summary.statusText,
          joinedAt,
          roles,
        };
      }
      if (lookup.kind === 'profile') {
        const profile = lookup.profile;
        const {state} = mapUserProfileStateToState(profile.state);
        return {
          id: profile.profileId,
          name: profile.alias || username,
          initials: (profile.alias || username)
            .trim()
            .slice(0, 1)
            .toUpperCase(),
          color: DEFAULT_AVATAR_FALLBACK_COLOR,
          username,
          photo: null,
          state,
          description: profile.description || undefined,
          createdAt: profile.metadata.createdAt,
          statusText: profile.statusText ?? '',
          joinedAt,
          roles,
        };
      }
      // Sin perfil no hay estado conocido: queda `hidden` en vez de presumir
      // que está en línea.
      return {
        id: username,
        name: username,
        initials: username.slice(0, 1).toUpperCase(),
        color: DEFAULT_AVATAR_FALLBACK_COLOR,
        username,
        photo: null,
        state: 'hidden' as const,
        ...(this.publicProfiles ? {profileStatus: 'loading' as const} : {}),
        description: undefined,
        createdAt: undefined,
        statusText: '',
        joinedAt,
        roles,
      };
    });
  }

  async kickMember(
    serverId: string,
    username: string,
    reason?: string,
  ): Promise<void> {
    try {
      const suffix = reason?.trim()
        ? `?reason=${encodeURIComponent(reason.trim())}`
        : '';
      await this.client.request<void>(
        `${Endpoints.servers.kickMember(serverId, username)}${suffix}`,
        {method: 'DELETE', auth: true},
      );
      await this.membersCache
        ?.removeMember(serverId, username)
        .catch(() => undefined);
    } catch (error) {
      throw toModerationError(error, KICK_FAILURES);
    }
  }

  async banMember(
    serverId: string,
    username: string,
    reason?: string,
  ): Promise<void> {
    try {
      const body: BanMemberRequest & {reason?: string} = {username, reason};
      await this.client.request<void>(Endpoints.servers.bans(serverId), {
        method: 'POST',
        body,
        auth: true,
      });
      await this.membersCache
        ?.removeMember(serverId, username)
        .catch(() => undefined);
    } catch (error) {
      throw toModerationError(error, BAN_FAILURES);
    }
  }

  async leaveServer(serverId: string): Promise<void> {
    try {
      await this.client.request<void>(Endpoints.servers.leave(serverId), {
        method: 'DELETE',
        auth: true,
      });
      void this.serversCache?.remove(serverId).catch(() => undefined);
      await this.membersCache?.remove(serverId).catch(() => undefined);
      await this.channelsCache?.remove(serverId).catch(() => undefined);
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        throw new LeaveServerError('owner');
      }
      if (error instanceof ApiError && error.status === 404) {
        throw new LeaveServerError('notMember');
      }
      throw error;
    }
  }

  async unbanMember(serverId: string, username: string): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.unbanMember(serverId, username),
        {method: 'DELETE', auth: true},
      );
    } catch (error) {
      throw toModerationError(error, UNBAN_FAILURES);
    }
  }

  async listBans(serverId: string): Promise<ServerBan[]> {
    try {
      const bans = await this.client.request<ServerBanResponse[]>(
        Endpoints.servers.bans(serverId),
        {auth: true},
      );
      return bans.map(toServerBan);
    } catch (error) {
      throw toModerationError(error, LIST_BANS_FAILURES);
    }
  }

  async muteMember(
    serverId: string,
    username: string,
    durationSeconds: number,
    reason?: string,
  ): Promise<ServerMute> {
    try {
      const body: MuteMemberRequest = {username, durationSeconds, reason};
      const mute = await this.client.request<ServerMuteResponse>(
        Endpoints.servers.mutes(serverId),
        {method: 'POST', body, auth: true},
      );
      return toServerMute(mute);
    } catch (error) {
      throw toModerationError(error, MUTE_FAILURES);
    }
  }

  async unmuteMember(serverId: string, username: string): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.unmuteMember(serverId, username),
        {method: 'DELETE', auth: true},
      );
    } catch (error) {
      throw toModerationError(error, UNMUTE_FAILURES);
    }
  }

  async listMutedMembers(serverId: string): Promise<ServerMute[]> {
    try {
      const mutes = await this.client.request<ServerMuteResponse[]>(
        Endpoints.servers.mutes(serverId),
        {auth: true},
      );
      return mutes.map(toServerMute);
    } catch (error) {
      throw toModerationError(error, LIST_MUTES_FAILURES);
    }
  }

  async getBlockedWords(serverId: string): Promise<string[]> {
    try {
      const response = await this.client.request<ServerBlockedWordsResponse>(
        Endpoints.servers.blockedWords(serverId),
        {auth: true},
      );
      return response.words;
    } catch (error) {
      throw toModerationError(error, BLOCKED_WORDS_FAILURES);
    }
  }

  async updateBlockedWords(
    serverId: string,
    words: string[],
  ): Promise<string[]> {
    try {
      const body: UpdateBlockedWordsRequest = {words};
      const response = await this.client.request<ServerBlockedWordsResponse>(
        Endpoints.servers.blockedWords(serverId),
        {method: 'PUT', body, auth: true},
      );
      return response.words;
    } catch (error) {
      throw toModerationError(error, BLOCKED_WORDS_FAILURES);
    }
  }

  async listAuditLog(
    serverId: string,
    page?: AuditLogPage,
  ): Promise<ModerationAuditEntry[]> {
    try {
      const entries = await this.client.request<ModerationAuditEntryResponse[]>(
        Endpoints.servers.auditLog(serverId, page),
        {auth: true},
      );
      return entries.map(toModerationAuditEntry);
    } catch (error) {
      throw toModerationError(error, AUDIT_LOG_FAILURES);
    }
  }

  async createReport(
    serverId: string,
    targetType: ReportTargetType,
    targetRef: string,
    reason: string,
    context?: string,
    channelId?: string,
  ): Promise<ModerationReport> {
    try {
      const body: CreateReportRequest = {
        targetType,
        targetRef,
        reason,
        context,
        channelId,
      };
      const report = await this.client.request<ServerReportResponse>(
        Endpoints.servers.reports(serverId),
        {method: 'POST', body, auth: true},
      );
      return toServerReport(report);
    } catch (error) {
      if (error instanceof ApiError && isReportAlreadyPending(error.body)) {
        throw new ReportAlreadyPendingError();
      }
      throw toModerationError(error, REPORT_FAILURES);
    }
  }

  async listReports(
    serverId: string,
    status: ReportStatus | 'all' = 'pending',
  ): Promise<ModerationReport[]> {
    try {
      const reports = await this.client.request<ServerReportResponse[]>(
        `${Endpoints.servers.reports(serverId)}?status=${status}`,
        {auth: true},
      );
      return reports.map(toServerReport);
    } catch (error) {
      throw toModerationError(error, LIST_REPORTS_FAILURES);
    }
  }

  async resolveReport(
    serverId: string,
    reportId: number,
    status: 'resolved' | 'dismissed',
  ): Promise<ModerationReport> {
    try {
      const body: ResolveReportRequest = {status};
      const report = await this.client.request<ServerReportResponse>(
        Endpoints.servers.report(serverId, reportId),
        {method: 'PATCH', body, auth: true},
      );
      return toServerReport(report);
    } catch (error) {
      throw toModerationError(error, RESOLVE_REPORTS_FAILURES);
    }
  }

  async listReportsGrouped(
    serverId: string,
    status: ReportStatus | 'all' = 'pending',
  ): Promise<ModerationReportGroup[]> {
    try {
      // TODO: Definir ServerReportGroupResponse en @discordia/contracts
      // Por ahora usamos any y mapeamos manualmente
      const groups = await this.client.request<any[]>(
        `${Endpoints.servers.reports(serverId)}/grouped?status=${status}`,
        {auth: true},
      );
      return groups.map(toServerReportGroup);
    } catch (error) {
      throw toModerationError(error, LIST_REPORTS_FAILURES);
    }
  }

  async resolveReportWithActions(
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
  ): Promise<ModerationReport> {
    try {
      // TODO: Definir ResolveReportWithActionsRequest en @discordia/contracts
      const body = {
        status: action.status,
        deleteMessage: action.deleteMessage || false,
        channelId: action.channelId,
        messageId: action.messageId,
        targetUsername: action.targetUsername,
        muteUser: action.muteUser || false,
        muteDurationSeconds: action.muteDurationSeconds,
        muteReason: action.muteReason,
        banUser: action.banUser || false,
        banReason: action.banReason,
        kickUser: action.kickUser || false,
        kickReason: action.kickReason,
      };
      const report = await this.client.request<ServerReportResponse>(
        `${Endpoints.servers.reports(serverId)}/${reportId}/resolve-with-actions`,
        {method: 'PATCH', body, auth: true},
      );
      return toServerReport(report);
    } catch (error) {
      throw toModerationError(error, RESOLVE_REPORTS_FAILURES);
    }
  }

  peekMessages(channelId: string): MessagePage | null {
    return this.messages.peekMessages?.(channelId) ?? null;
  }

  getCachedMessages(
    channelId: string,
    before?: number,
    direction?: 'older' | 'newer',
  ): Promise<MessagePage | null> {
    return (
      this.messages.getCachedMessages?.(channelId, before, direction) ??
      Promise.resolve(null)
    );
  }

  messageWindow(channelId: string) {
    return this.messages.messageWindow?.(channelId);
  }

  listMessages(
    channelId: string,
    before?: number,
    options?: {direction?: 'older' | 'newer'; limit?: number},
  ): Promise<MessagePage> {
    if (options) return this.messages.listMessages(channelId, before, options);
    return before === undefined
      ? this.messages.listMessages(channelId)
      : this.messages.listMessages(channelId, before);
  }

  listMessagesAround(channelId: string, seq: number): Promise<MessagePage> {
    return this.messages.listMessagesAround(channelId, seq);
  }

  listMessagesAfter(channelId: string, afterSeq: number): Promise<MessagePage> {
    return this.messages.listMessagesAfter(channelId, afterSeq);
  }

  searchMessages(
    serverId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ): Promise<MessageSearchPage> {
    return this.messages.searchMessages(serverId, query, author, limit, offset);
  }

  sendMessage(channelId: string, text: string): Promise<ChatMessage> {
    return this.messages.sendMessage(channelId, text);
  }

  sendMessageWithAttachment(
    channelId: string,
    text: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ChatMessage>> {
    return (
      this.messages.sendMessageWithAttachment?.(channelId, text, attempt) ??
      Promise.reject(new Error('El envío de adjuntos no está disponible'))
    );
  }

  subscribeToMessages(
    channelId: string,
    onEvent: (event: ChannelMessageEvent) => void,
  ): () => void {
    return this.messages.subscribeToMessages(channelId, onEvent);
  }

  editMessage(
    channelId: string,
    messageId: string,
    text: string,
  ): Promise<void> {
    return this.messages.editMessage(channelId, messageId, text);
  }

  deleteMessage(channelId: string, messageId: string): Promise<void> {
    return this.messages.deleteMessage(channelId, messageId);
  }

  toggleReaction(
    channelId: string,
    messageId: string,
    emoji: string,
  ): Promise<void> {
    return this.messages.toggleReaction(channelId, messageId, emoji);
  }

  listDirectMessages(): Promise<DirectMessageConversation[]> {
    return this.messages.listDirectMessages();
  }
}
