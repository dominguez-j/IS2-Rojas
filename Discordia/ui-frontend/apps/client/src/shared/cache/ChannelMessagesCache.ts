import {z} from 'zod';
import {
  CHANNEL_MESSAGES_MAX_CACHE_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
} from './channelMessageLimits';
export {
  CHANNEL_MESSAGES_MAX_CACHE_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
} from './channelMessageLimits';

const mentionSchema = z.object({
  kind: z.enum(['user', 'role', 'everyone']),
  target: z.string().min(1),
});

const messageSchema = z.object({
  id: z.string().min(1),
  seq: z.number().int().nonnegative(),
  channelId: z.string().optional(),
  author: z.string().min(1),
  content: z.string(),
  createdAt: z.string().datetime({offset: true}),
  editedAt: z.string().datetime({offset: true}).nullable(),
  // Opcional para leer snapshots viejos que no tenían menciones.
  mentions: z.array(mentionSchema).optional(),
});
const snapshotSchema = z.object({
  account: z.string().min(1),
  channelId: z.string().min(1),
  serverId: z.string().optional(),
  items: z.array(messageSchema),
  nextBefore: z.number().int().nonnegative().nullable(),
  nextAfter: z.number().int().nonnegative().nullable(),
});

export type CachedChannelMessage = z.infer<typeof messageSchema>;
export type ChannelMessagesSnapshot = z.infer<typeof snapshotSchema>;
export type CachedMessagePage = Pick<
  ChannelMessagesSnapshot,
  'items' | 'nextBefore' | 'nextAfter'
>;

export interface ChannelMessagesStorage {
  list?(): Promise<unknown[]>;
  get(key: string): Promise<unknown>;
  put(key: string, snapshot: ChannelMessagesSnapshot): Promise<void>;
  remove(key: string): Promise<void>;
}

export type MessageCacheChange = {
  kind: 'read' | 'replace' | 'older' | 'upsert' | 'edit' | 'delete';
  id?: string;
};
type MessageViewBinding = {
  skipHydrate?: boolean;
  read(): CachedMessagePage | null;
  apply(page: CachedMessagePage, change: MessageCacheChange): void;
  clear(): void;
};

export interface ChannelMessagesCacheAccess {
  associateServer?(serverId: string, channelIds: string[]): void;
  removeMissingServers?(
    ids: ReadonlySet<string>,
    removeUnassociated?: boolean,
  ): Promise<void>;
  sharedView?<T>(channelId: string, create: () => T): T;
  bindView?(channelId: string, binding: MessageViewBinding): void;
  /** Mensajes disponibles inmediatamente en la ventana acotada, sin I/O. */
  peek(channelId: string): CachedMessagePage | null;
  get(channelId: string): Promise<CachedMessagePage | null>;
  replace(channelId: string, page: CachedMessagePage): Promise<void>;
  mergeOlder(channelId: string, page: CachedMessagePage): Promise<void>;
  upsert(channelId: string, message: CachedChannelMessage): Promise<void>;
  edit(channelId: string, messageId: string, text: string): Promise<void>;
  deleteMessage(
    channelId: string,
    messageId: string,
    seq?: number,
  ): Promise<void>;
  remove(channelId: string): Promise<void>;
}

const keyFor = (account: string, channelId: string) =>
  JSON.stringify([account, channelId]);

/**
 * Conserva el historial según channelMessageLimits por canal y cuenta. Ordena por
 * seq de llegada al servidor: leer historia antigua no expulsa mensajes nuevos.
 * No persiste perfiles, imágenes, URLs ni mensajes optimistas.
 */
export class ChannelMessagesCache {
  private readonly serverByChannel = new Map<string, string>();
  private readonly allowedServers = new Map<string, ReadonlySet<string>>();
  private readonly blocked = new Set<string>();
  private pending: Promise<unknown> = Promise.resolve();
  private readonly views = new Map<string, unknown>();
  private readonly bindings = new Map<string, MessageViewBinding>();
  private readonly memory = new Map<string, CachedMessagePage>();
  private readonly revisions = new Map<string, number>();
  private readonly dirty = new Set<string>();
  constructor(private readonly storage: ChannelMessagesStorage) {}

  forAccount(account: string): ChannelMessagesCacheAccess {
    const normalized = account.toLowerCase();
    const key = (channelId: string) => keyFor(normalized, channelId);
    const read = async (
      channelId: string,
    ): Promise<CachedMessagePage | null> => {
      const parsed = snapshotSchema.safeParse(
        await this.storage.get(key(channelId)),
      );
      if (
        !parsed.success ||
        parsed.data.account !== normalized ||
        parsed.data.channelId !== channelId ||
        this.blocked.has(key(channelId))
      )
        return null;
      if (parsed.data.serverId)
        this.serverByChannel.set(key(channelId), parsed.data.serverId);
      return this.bound(channelId, parsed.data);
    };
    const prepare = (channelId: string, page: CachedMessagePage) =>
      snapshotSchema.parse({
        account: normalized,
        channelId,
        serverId: this.serverByChannel.get(key(channelId)),
        ...this.bound(channelId, page),
      });
    const memoryFor = (channelId: string) =>
      this.bindings.get(key(channelId))?.read() ??
      this.memory.get(key(channelId)) ??
      null;
    const remember = (
      channelId: string,
      page: CachedMessagePage,
      change: MessageCacheChange = {kind: 'read'},
    ) => {
      const binding = this.bindings.get(key(channelId));
      if (binding) {
        binding.apply(page, change);
        return;
      }
      const previous = this.memory.get(key(channelId));
      const size = Math.min(
        CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
        (previous?.items.length ?? CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE) +
          (change.kind === 'upsert' &&
          !previous?.items.some(item => item.id === change.id)
            ? 1
            : 0),
      );
      this.memory.set(key(channelId), this.bound(channelId, page, size));
    };

    // La memoria se modifica antes del primer await. La revisión evita que una
    // lectura/escritura en disco anterior restaure mensajes editados o borrados.
    const mutate = async (
      channelId: string,
      change: (previous: CachedMessagePage | null) => CachedMessagePage | null,
      readPrevious = true,
      mutation: MessageCacheChange = {kind: 'replace'},
    ): Promise<void> => {
      if (this.blocked.has(key(channelId))) return;
      const previousMemory = memoryFor(channelId);
      const needsOverlay = this.dirty.has(key(channelId));
      const proposed = change(previousMemory);
      const immediate = proposed ? prepare(channelId, proposed) : null;
      const revision = (this.revisions.get(key(channelId)) ?? 0) + 1;
      this.revisions.set(key(channelId), revision);
      this.dirty.add(key(channelId));
      if (immediate) remember(channelId, immediate, mutation);
      return this.serial(async () => {
        if (this.blocked.has(key(channelId))) return;
        const persisted = readPrevious ? await read(channelId) : null;
        const previous =
          needsOverlay && previousMemory
            ? this.overlayMemory(persisted, previousMemory)
            : persisted;
        const next = change(previous);
        if (!next) return;
        const snapshot = prepare(channelId, next);
        if (this.revisions.get(key(channelId)) === revision)
          remember(channelId, snapshot, mutation);
        if (this.blocked.has(key(channelId))) return;
        await this.storage.put(key(channelId), snapshot);
        if (this.revisions.get(key(channelId)) === revision)
          this.dirty.delete(key(channelId));
      });
    };

    const access: ChannelMessagesCacheAccess = {
      associateServer: (serverId, channelIds) => {
        for (const channelId of channelIds) {
          this.serverByChannel.set(key(channelId), serverId);
          if (this.allowedServers.get(normalized)?.has(serverId) !== false)
            this.blocked.delete(key(channelId));
          else {
            this.blocked.add(key(channelId));
            this.bindings.get(key(channelId))?.clear();
          }
        }
      },
      removeMissingServers: async (ids, removeUnassociated = false) => {
        this.allowedServers.set(normalized, new Set(ids));
        const removals: Promise<void>[] = [];
        const revoke = (channelKey: string) => {
          const [owner, channelId] = JSON.parse(channelKey) as [string, string];
          if (owner !== normalized) return;
          const serverId = this.serverByChannel.get(channelKey);
          if (
            serverId
              ? this.allowedServers.get(normalized)?.has(serverId)
              : !removeUnassociated
          )
            return;
          this.blocked.add(channelKey);
          removals.push(access.remove(channelId));
        };
        for (const channelKey of new Set([
          ...this.bindings.keys(),
          ...this.memory.keys(),
        ]))
          revoke(channelKey);
        const snapshots = await this.serial(
          async () => (await this.storage.list?.()) ?? [],
        );
        for (const value of snapshots) {
          const parsed = snapshotSchema.safeParse(value);
          if (!parsed.success || parsed.data.account !== normalized) continue;
          const channelKey = key(parsed.data.channelId);
          if (parsed.data.serverId)
            this.serverByChannel.set(channelKey, parsed.data.serverId);
          revoke(channelKey);
        }
        await Promise.allSettled(removals);
      },
      sharedView: <T>(channelId: string, create: () => T): T => {
        if (!this.views.has(key(channelId)))
          this.views.set(key(channelId), create());
        return this.views.get(key(channelId)) as T;
      },
      bindView: (channelId, binding) => {
        const previous = memoryFor(channelId);
        this.bindings.set(key(channelId), binding);
        this.memory.delete(key(channelId));
        if (previous && !binding.skipHydrate)
          binding.apply(previous, {kind: 'read'});
      },
      peek: channelId => {
        if (this.blocked.has(key(channelId))) return null;
        const page = memoryFor(channelId);
        return page
          ? {...page, items: page.items.map(message => ({...message}))}
          : null;
      },
      get: channelId => {
        if (this.blocked.has(key(channelId))) return Promise.resolve(null);
        const revision = this.revisions.get(key(channelId)) ?? 0;
        return this.serial(async () => {
          const page = await read(channelId);
          if (
            page &&
            !this.dirty.has(key(channelId)) &&
            (this.revisions.get(key(channelId)) ?? 0) === revision
          )
            remember(channelId, page);
          return page;
        });
      },
      replace: (channelId, page) =>
        mutate(
          channelId,
          previous => {
            if (
              !previous ||
              page.nextBefore === null ||
              page.items.length === 0
            )
              return page;
            const ids = new Set(page.items.map(message => message.id));
            if (!previous.items.some(message => ids.has(message.id)))
              return page;
            const first = page.items[0]!.seq;
            const older = previous.items.filter(message => message.seq < first);
            return {
              ...page,
              items: [...older, ...page.items],
              nextBefore:
                older.length > 0 ? previous.nextBefore : page.nextBefore,
            };
          },
          true,
          {kind: 'replace'},
        ),
      mergeOlder: (channelId, page) =>
        mutate(
          channelId,
          previous => {
            if (!previous) return page;
            const oldest = previous.items[0]?.seq;
            const incomingOldest = page.items[0]?.seq;
            return {
              items: [...page.items, ...previous.items],
              nextBefore:
                oldest === undefined ||
                (incomingOldest !== undefined && incomingOldest < oldest)
                  ? page.nextBefore
                  : previous.nextBefore,
              nextAfter: previous.nextAfter,
            };
          },
          true,
          {kind: 'older'},
        ),
      upsert: (channelId, message) =>
        mutate(
          channelId,
          previous => ({
            items: [...(previous?.items ?? []), message],
            nextBefore: previous ? previous.nextBefore : message.seq,
            nextAfter: Math.max(previous?.nextAfter ?? 0, message.seq),
          }),
          true,
          {kind: 'upsert', id: message.id},
        ),
      edit: (channelId, messageId, text) => {
        const editedAt = new Date().toISOString();
        return mutate(
          channelId,
          previous =>
            previous
              ? {
                  ...previous,
                  items: previous.items.map(message =>
                    message.id === messageId
                      ? {
                          ...message,
                          content: text,
                          editedAt: message.editedAt ?? editedAt,
                        }
                      : message,
                  ),
                }
              : null,
          true,
          {kind: 'edit', id: messageId},
        );
      },
      deleteMessage: (channelId, messageId, seq) =>
        mutate(
          channelId,
          previous =>
            previous
              ? {
                  ...previous,
                  items: previous.items.filter(
                    message => message.id !== messageId,
                  ),
                  nextAfter:
                    seq === undefined
                      ? previous.nextAfter
                      : Math.max(previous.nextAfter ?? 0, seq),
                }
              : null,
          true,
          {kind: 'delete', id: messageId},
        ),
      remove: channelId => {
        this.revisions.set(
          key(channelId),
          (this.revisions.get(key(channelId)) ?? 0) + 1,
        );
        this.memory.delete(key(channelId));
        this.bindings.get(key(channelId))?.clear();
        this.dirty.add(key(channelId));
        const revision = this.revisions.get(key(channelId));
        return this.serial(async () => {
          await this.storage.remove(key(channelId));
          if (this.revisions.get(key(channelId)) === revision)
            this.dirty.delete(key(channelId));
        });
      },
    };
    return access;
  }

  /** Una escritura fallida no permite que una mutación posterior restaure el disco viejo. */
  private overlayMemory(
    persisted: CachedMessagePage | null,
    memory: CachedMessagePage,
  ): CachedMessagePage {
    const first = memory.items[0]?.seq;
    if (!persisted || first === undefined) return memory;
    return {
      items: [
        ...persisted.items.filter(message => message.seq < first),
        ...memory.items,
      ],
      nextBefore: persisted.nextBefore,
      nextAfter: Math.max(persisted.nextAfter ?? 0, memory.nextAfter ?? 0),
    };
  }

  private bound(
    channelId: string,
    page: CachedMessagePage,
    limit = CHANNEL_MESSAGES_MAX_CACHE_SIZE,
  ): CachedMessagePage {
    const byId = new Map(
      page.items
        .filter(
          message =>
            message.channelId === undefined || message.channelId === channelId,
        )
        .map(message => [message.id, message]),
    );
    const ordered = [...byId.values()].sort((a, b) => a.seq - b.seq);
    const items = ordered.slice(-limit);
    return {
      items,
      nextBefore:
        ordered.length > items.length ? items[0]!.seq : page.nextBefore,
      nextAfter: page.nextAfter,
    };
  }

  private serial<T>(operation: () => Promise<T>): Promise<T> {
    const result = this.pending.then(operation, operation);
    this.pending = result.then(
      () => undefined,
      () => undefined,
    );
    return result;
  }
}
