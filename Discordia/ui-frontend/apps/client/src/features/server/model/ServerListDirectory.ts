import {signal} from '@preact/signals-react';
import {
  OrderedListResource,
  type OrderedListSource,
} from '../../../shared/cache/OrderedListResource';
import {SERVER_LIST_CACHE_LIMITS} from '../../../shared/cache/serverListCacheLimits';
import type {ServerSummary} from './ServerModel';

export interface ServerListCacheAccess {
  directory(load: () => Promise<ServerSummary[]>): ServerListDirectory;
  remove(serverId: string): Promise<void>;
}

export class ServerListDirectory extends OrderedListResource<ServerSummary> {
  readonly confirmedIds = signal<ReadonlySet<string> | null>(null);

  constructor(source: OrderedListSource<ServerSummary>) {
    super(
      SERVER_LIST_CACHE_LIMITS,
      source,
      server => server.id,
      (a, b) => JSON.stringify(a) === JSON.stringify(b),
    );
    this.configure(source);
  }

  override configure(source: OrderedListSource<ServerSummary>): void {
    super.configure({
      ...source,
      confirmed: items => {
        this.confirmedIds.value = new Set(items.map(item => item.id));
        source.confirmed?.(items);
      },
    });
  }

  override refresh(): Promise<void> {
    this.confirmedIds.value = null;
    return super.refresh();
  }

  exclude(serverId: string): void {
    this.removeWhere(server => server.id === serverId);
    if (this.confirmedIds.value?.has(serverId))
      this.confirmedIds.value = new Set(
        [...this.confirmedIds.value].filter(id => id !== serverId),
      );
  }
}
