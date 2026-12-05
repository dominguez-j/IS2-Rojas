import {ServerMemberDirectory} from './ServerMemberDirectory';
import {MEMBER_CACHE_LIMITS} from './memberCacheLimits';
import {z} from 'zod';

const memberSchema = z.object({
  username: z.string().min(1),
  userId: z.string().optional(),
  roles: z.array(z.string()).default([]),
  joinedAt: z.string().optional(),
});
const snapshotSchema = z.object({
  account: z.string().min(1),
  serverId: z.string().min(1),
  lastUsed: z.number().finite(),
  members: z.array(memberSchema),
});

/** Pertenencia y roles; no guarda perfiles, imágenes, URLs ni credenciales. */
export type CachedServerMember = z.infer<typeof memberSchema>;
export type ServerMembersSnapshot = z.infer<typeof snapshotSchema>;

export interface ServerMembersStorage {
  get(key: string): Promise<unknown>;
  list(): Promise<unknown[]>;
  put(key: string, snapshot: ServerMembersSnapshot): Promise<void>;
  remove(key: string): Promise<void>;
}

export interface ServerMembersCacheAccess {
  removeMissing?(ids: ReadonlySet<string>): Promise<ReadonlySet<string>>;
  directory?(
    serverId: string,
    load: () => Promise<CachedServerMember[]>,
    isAccessError: (error: unknown) => boolean,
  ): ServerMemberDirectory;
  get(serverId: string): Promise<CachedServerMember[] | null>;
  save(serverId: string, members: CachedServerMember[]): Promise<void>;
  remove(serverId: string): Promise<void>;
  removeMember(serverId: string, username: string): Promise<void>;
}

export const SERVER_MEMBERS_CACHE_LIMIT_BYTES =
  MEMBER_CACHE_LIMITS.MAX_CACHE_SIZE;
const keyFor = (account: string, serverId: string) =>
  JSON.stringify([account, serverId]);

/** Caché persistente separada de perfiles, acotada por tamaño lógico y LRU. */
export class ServerMembersCache {
  private readonly directories = new Map<string, ServerMemberDirectory>();
  private pending: Promise<unknown> = Promise.resolve();
  constructor(
    private readonly storage: ServerMembersStorage,
    private readonly limit = SERVER_MEMBERS_CACHE_LIMIT_BYTES,
  ) {}

  forAccount(account: string): ServerMembersCacheAccess {
    const normalized = account.toLowerCase();
    const access: ServerMembersCacheAccess = {
      removeMissing: async ids => {
        const removed = new Set<string>();
        const removals: Promise<void>[] = [];
        for (const [key, directory] of this.directories) {
          const [owner, serverId] = JSON.parse(key) as [string, string];
          if (owner === normalized && !ids.has(serverId)) {
            removed.add(serverId);
            removals.push(directory.invalidate());
          }
        }
        const snapshots = await this.storage.list();
        for (const value of snapshots) {
          const parsed = snapshotSchema.safeParse(value);
          if (
            parsed.success &&
            parsed.data.account === normalized &&
            !ids.has(parsed.data.serverId)
          ) {
            removed.add(parsed.data.serverId);
            removals.push(access.remove(parsed.data.serverId));
          }
        }
        await Promise.allSettled(removals);
        return removed;
      },
      directory: (serverId, load, isAccessError) => {
        const key = keyFor(normalized, serverId);
        const source = {
          read: async () => {
            const items = await access.get(serverId);
            return items ? {items, offset: 0, total: items.length} : null;
          },
          load,
          save: async (snapshot: {items: CachedServerMember[]}) => {
            await access.save(serverId, snapshot.items);
          },
          remove: () => this.serial(() => this.storage.remove(key)),
          isAccessError,
        };
        let directory = this.directories.get(key);
        if (!directory) {
          directory = new ServerMemberDirectory(normalized, source);
          this.directories.set(key, directory);
        }
        directory.configure(source);
        return directory;
      },
      get: serverId =>
        this.serial(async () => {
          const key = keyFor(normalized, serverId);
          const parsed = snapshotSchema.safeParse(await this.storage.get(key));
          if (
            !parsed.success ||
            parsed.data.account !== normalized ||
            parsed.data.serverId !== serverId
          )
            return null;
          await this.storage.put(key, {...parsed.data, lastUsed: Date.now()});
          return parsed.data.members;
        }),
      save: (serverId, members) =>
        this.serial(async () => {
          const snapshot = snapshotSchema.parse({
            account: normalized,
            serverId,
            members,
            lastUsed: Date.now(),
          });
          await this.storage.put(keyFor(normalized, serverId), snapshot);
          await this.evict(normalized);
        }),
      remove: serverId =>
        this.directories.get(keyFor(normalized, serverId))?.invalidate() ??
        this.serial(() => this.storage.remove(keyFor(normalized, serverId))),
      removeMember: (serverId, username) =>
        this.serial(async () => {
          const key = keyFor(normalized, serverId);
          this.directories
            .get(key)
            ?.removeWhere(
              member =>
                member.username.toLowerCase() === username.toLowerCase(),
            );
          const parsed = snapshotSchema.safeParse(await this.storage.get(key));
          if (!parsed.success) return;
          await this.storage.put(key, {
            ...parsed.data,
            members: parsed.data.members.filter(
              member =>
                member.username.toLowerCase() !== username.toLowerCase(),
            ),
          });
        }),
    };
    return access;
  }

  private async evict(account: string): Promise<void> {
    const snapshots = (await this.storage.list())
      .flatMap(value => {
        const parsed = snapshotSchema.safeParse(value);
        return parsed.success && parsed.data.account === account
          ? [parsed.data]
          : [];
      })
      .sort((a, b) => a.lastUsed - b.lastUsed);
    let bytes = snapshots.reduce(
      (total, item) => total + JSON.stringify(item).length * 2,
      0,
    );
    for (const item of snapshots) {
      if (bytes <= this.limit) break;
      await this.storage.remove(keyFor(item.account, item.serverId));
      bytes -= JSON.stringify(item).length * 2;
    }
  }

  private serial<T>(operation: () => Promise<T>): Promise<T> {
    const result = this.pending.then(operation, operation);
    this.pending = result.catch(() => undefined);
    return result;
  }
}
