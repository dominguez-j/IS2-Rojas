import {computed, signal} from '@preact/signals-react';
import {z} from 'zod';
import {
  SlidingWindow,
  type WindowDirection,
} from '../../../shared/cache/SlidingWindow';
import type {SnapshotStorage} from '../../../shared/cache/SnapshotStorage';
import {
  CHANNEL_WINDOW_LIMITS,
  type ChannelDirectory,
  type DirectoryChannel,
  type DirectoryMeta,
  type ServerChannelsCacheAccess,
} from '../model/ChannelDirectory';
import type {Channel, ServerDetail} from '../model/ServerModel';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';

const channelSchema = z.object({
  id: z.string(),
  name: z.string(),
  index: z.number(),
  kind: z.enum(['text', 'announcement', 'voice']),
  description: z.string().optional(),
  topic: z.string().optional(),
  myPermissions: z.array(z.string()).optional(),
});
const snapshotSchema = z.object({
  account: z.string(),
  serverId: z.string(),
  offset: z.number().int().nonnegative(),
  total: z.number().int().nonnegative(),
  items: z.array(z.object({categoryId: z.string(), channel: channelSchema})),
  meta: z.object({
    id: z.string(),
    name: z.string(),
    label: z.string(),
    color: z.string(),
    ownerUsername: z.string(),
    description: z.string().optional(),
    defaultRoleId: z.number().nullable().optional(),
    myPermissions: z.array(z.string()),
    categories: z.array(
      z.object({
        id: z.string(),
        title: z.string(),
        index: z.number(),
        count: z.number(),
      }),
    ),
  }),
});
type Snapshot = z.infer<typeof snapshotSchema>;
const sameChannel = (a: Channel, b: Channel) =>
  a.id === b.id &&
  a.name === b.name &&
  a.index === b.index &&
  a.kind === b.kind &&
  a.topic === b.topic &&
  a.description === b.description &&
  (a.myPermissions ?? []).join('|') === (b.myPermissions ?? []).join('|');

/** Cachea canales filtrados por el backend con aislamiento de cuenta y servidor. */
export class ServerChannelsCache {
  private readonly entries = new Map<string, DirectoryEntry>();
  constructor(private readonly storage: SnapshotStorage) {}

  forAccount(account: string): ServerChannelsCacheAccess {
    const normalized = account.toLowerCase();
    const key = (serverId: string) => JSON.stringify([normalized, serverId]);
    const access: ServerChannelsCacheAccess = {
      removeMissing: async ids => {
        const removed = new Set<string>();
        const removals: Promise<void>[] = [];
        for (const [entryKey, entry] of this.entries) {
          const [owner, serverId] = JSON.parse(entryKey) as [string, string];
          if (owner === normalized && !ids.has(serverId)) {
            removed.add(serverId);
            removals.push(entry.invalidate());
          }
        }
        const values = (await this.storage.list?.()) ?? [];
        for (const value of values) {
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
      forServer: (serverId, load) => {
        let entry = this.entries.get(key(serverId));
        if (!entry) {
          entry = new DirectoryEntry(normalized, serverId, this.storage, load);
          this.entries.set(key(serverId), entry);
        }
        entry.load = load;
        return entry;
      },
      remove: async serverId => {
        const entry = this.entries.get(key(serverId));
        if (entry) await entry.invalidate();
        else await this.storage.remove(key(serverId));
      },
    };
    return access;
  }
}

class DirectoryEntry implements ChannelDirectory {
  readonly window = new SlidingWindow<DirectoryChannel, DirectoryMeta>(
    CHANNEL_WINDOW_LIMITS,
    row => row.channel.id,
    (a, b) =>
      a.categoryId === b.categoryId && sameChannel(a.channel, b.channel),
  );
  readonly selected = signal<Channel | null>(null);
  readonly waiting = signal(false);
  readonly detail = computed<ServerDetail | null>(() => {
    const current = this.window.store.value.value;
    if (!current?.meta) return null;
    const {categories, ...server} = current.meta;
    return {
      ...server,
      categories: categories
        .filter(
          category =>
            current.items.some(row => row.categoryId === category.id) ||
            category.count === 0,
        )
        .map(category => ({
          id: category.id,
          title: category.title,
          index: category.index,
          totalCount: category.count,
          channels: current.items
            .filter(row => row.categoryId === category.id)
            .map(row => row.channel),
        })),
    };
  });
  private revision = 0;
  private writes: Promise<void> = Promise.resolve();
  private fullRequest: Promise<ServerDetail> | null = null;

  constructor(
    private readonly account: string,
    private readonly serverId: string,
    private readonly storage: SnapshotStorage,
    public load: () => Promise<ServerDetail>,
  ) {}
  private get key(): string {
    return JSON.stringify([this.account, this.serverId]);
  }

  refresh(): Promise<void> {
    const current = this.window.value;
    return this.request(
      current.offset,
      Math.max(
        current.items.length,
        CHANNEL_WINDOW_LIMITS.MAX_CONTENT_STARTING_SIZE,
      ),
    );
  }
  move(direction: WindowDirection): Promise<void> {
    const target = this.window.target(direction);
    return target
      ? this.request(target.offset, target.count)
      : Promise.resolve();
  }
  private selectionRequest = 0;

  select(channelId: string): void {
    const request = ++this.selectionRequest;
    const channel = this.window.value.items.find(
      row => row.channel.id === channelId,
    )?.channel;
    if (channel) {
      this.selected.value = channel;
      return;
    }

    const revision = this.revision;
    void this.loadOnce()
      .then(detail => {
        if (this.revision !== revision || this.selectionRequest !== request)
          return;
        const selected = detail.categories
          .flatMap(category => category.channels)
          .find(row => row.id === channelId);
        if (selected) this.selected.value = selected;
      })
      .catch(() => undefined);
  }
  update(detail: ServerDetail): void {
    const source = this.flatten(detail);
    const current = this.window.value;
    this.revision += 1;
    this.fullRequest = null;
    this.publish(
      source,
      current.offset,
      Math.max(
        current.items.length,
        CHANNEL_WINDOW_LIMITS.MAX_CONTENT_STARTING_SIZE,
      ),
    );
    this.persist(source, this.window.value.offset, this.revision);
    this.waiting.value = false;
    this.window.store.finishLoading();
  }
  async invalidate(): Promise<void> {
    this.revision += 1;
    this.fullRequest = null;
    this.window.clear();
    this.selected.value = null;
    this.waiting.value = false;
    this.writes = this.writes
      .catch(() => undefined)
      .then(() => this.storage.remove(this.key))
      .catch(() => undefined);
    await this.writes;
  }

  private loadOnce(): Promise<ServerDetail> {
    if (this.fullRequest) return this.fullRequest;
    const request = this.load().finally(() => {
      if (this.fullRequest === request) this.fullRequest = null;
    });
    this.fullRequest = request;
    return request;
  }

  private async request(offset: number, count: number): Promise<void> {
    const revision = ++this.revision;
    let remoteApplied = false;
    let finished = false;
    const current = () => revision === this.revision;
    const present = this.window.value;
    this.waiting.value =
      !present.meta ||
      offset !== present.offset ||
      present.items.length < count;
    this.window.store.startLoading();
    void this.storage
      .get(this.key)
      .then(value => {
        const parsed = snapshotSchema.safeParse(value);
        if (!current() || remoteApplied || !parsed.success) return;
        const snapshot = parsed.data;
        if (
          snapshot.account !== this.account ||
          snapshot.serverId !== this.serverId ||
          snapshot.meta.id !== this.serverId
        )
          return;
        if (
          offset < snapshot.offset ||
          offset >= snapshot.offset + snapshot.items.length
        )
          return;
        this.publish(snapshot, offset, count);
        this.waiting.value =
          !finished &&
          this.window.value.items.length <
            Math.min(count, snapshot.total - offset);
      })
      .catch(() => undefined);
    try {
      const detail = await this.loadOnce();
      if (!current()) return;
      remoteApplied = true;
      const snapshot = this.flatten(detail);
      this.publish(snapshot, offset, count);
      this.persist(snapshot, this.window.value.offset, revision);
    } catch (error) {
      if (!current()) return;
      if (
        error instanceof ServerNotFoundError ||
        error instanceof ServerAccessDeniedError
      ) {
        remoteApplied = true;
        await this.invalidate();
      }
      this.window.store.pushError(error);
      throw error;
    } finally {
      finished = true;
      if (current()) {
        this.waiting.value = false;
        this.window.store.finishLoading();
      }
    }
  }

  private publish(source: Snapshot, offset: number, count: number): void {
    const start = Math.max(
      source.offset,
      Math.min(offset, Math.max(0, source.total - 1)),
    );
    const items = source.items.slice(
      start - source.offset,
      start - source.offset + count,
    );
    this.window.publish(items, source.meta, start, source.total);
    const previous = this.selected.value;
    const selected = previous
      ? source.items.find(row => row.channel.id === previous.id)?.channel
      : undefined;
    if (selected)
      this.selected.value =
        this.window.value.items.find(row => row.channel.id === selected.id)
          ?.channel ?? selected;
    else if (
      (source.offset === 0 && source.items.length === source.total) ||
      !previous
    ) {
      this.selected.value = this.window.value.items[0]?.channel ?? null;
    }
  }
  private flatten(detail: ServerDetail): Snapshot {
    const {categories, ...server} = detail;
    const ordered = [...categories].sort((a, b) => a.index - b.index);
    const items = ordered.flatMap(category =>
      [...category.channels]
        .sort((a, b) => a.index - b.index)
        .map(channel => ({categoryId: category.id, channel})),
    );
    return snapshotSchema.parse({
      account: this.account,
      serverId: this.serverId,
      offset: 0,
      total: items.length,
      items,
      meta: {
        ...server,
        categories: ordered.map(category => ({
          id: category.id,
          title: category.title,
          index: category.index,
          count: category.channels.length,
        })),
      },
    });
  }
  private persist(source: Snapshot, offset: number, revision: number): void {
    const start = Math.max(source.offset, offset);
    const snapshot = {
      ...source,
      offset: start,
      items: source.items.slice(
        start - source.offset,
        start - source.offset + CHANNEL_WINDOW_LIMITS.MAX_CACHE_SIZE,
      ),
    };
    this.writes = this.writes
      .catch(() => undefined)
      .then(async () => {
        if (revision === this.revision)
          await this.storage.put(this.key, snapshot);
      })
      .catch(() => undefined);
  }
}
