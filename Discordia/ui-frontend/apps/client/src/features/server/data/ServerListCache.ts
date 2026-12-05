import {z} from 'zod';
import type {SnapshotStorage} from '../../../shared/cache/SnapshotStorage';
import {SERVER_LIST_CACHE_LIMITS} from '../../../shared/cache/serverListCacheLimits';
import {
  ServerListDirectory,
  type ServerListCacheAccess,
} from '../model/ServerListDirectory';
import type {ServerSummary} from '../model/ServerModel';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';

const snapshotSchema = z.object({
  account: z.string(),
  offset: z.number().int().nonnegative(),
  total: z.number().int().nonnegative(),
  items: z
    .array(
      z.object({
        id: z.string(),
        name: z.string(),
        label: z.string(),
        color: z.string(),
        ownerUsername: z.string(),
      }),
    )
    .max(SERVER_LIST_CACHE_LIMITS.MAX_CACHE_SIZE),
});

export class ServerListCache {
  private readonly directories = new Map<string, ServerListDirectory>();

  constructor(private readonly storage: SnapshotStorage) {}

  forAccount(
    account: string,
    confirmed: (ids: ReadonlySet<string>) => void,
  ): ServerListCacheAccess {
    const key = account.toLowerCase();
    return {
      directory: load => {
        const source = {
          read: async () => {
            const parsed = snapshotSchema.safeParse(
              await this.storage.get(key),
            );
            return parsed.success && parsed.data.account === key
              ? parsed.data
              : null;
          },
          load,
          save: async (snapshot: {items: ServerSummary[]; total: number}) => {
            const offset = 0;
            await this.storage.put(
              key,
              snapshotSchema.parse({
                account: key,
                offset,
                total: snapshot.total,
                items: snapshot.items.slice(
                  offset,
                  offset + SERVER_LIST_CACHE_LIMITS.MAX_CACHE_SIZE,
                ),
              }),
            );
          },
          remove: () => this.storage.remove(key),
          isAccessError: (error: unknown) =>
            error instanceof ServerAccessDeniedError ||
            error instanceof ServerNotFoundError,
          confirmed: (items: ServerSummary[]) =>
            confirmed(new Set(items.map(item => item.id))),
        };
        let directory = this.directories.get(key);
        if (!directory) {
          directory = new ServerListDirectory(source);
          this.directories.set(key, directory);
        }
        directory.configure(source);
        return directory;
      },
      remove: async serverId => {
        this.directories.get(key)?.exclude(serverId);
        const parsed = snapshotSchema.safeParse(await this.storage.get(key));
        if (!parsed.success || parsed.data.account !== key) return;
        const items = parsed.data.items.filter(
          server => server.id !== serverId,
        );
        await this.storage.put(key, {
          ...parsed.data,
          items,
          total: Math.max(
            items.length,
            parsed.data.total - (parsed.data.items.length - items.length),
          ),
        });
      },
    };
  }
}
