import type {ReadonlySignal} from '@preact/signals-react';
import type {
  SlidingWindow,
  WindowDirection,
} from '../../../shared/cache/SlidingWindow';
import type {Channel, ServerDetail} from './ServerModel';

/** Límites en entradas por cuenta y servidor. */
export const CHANNEL_WINDOW_LIMITS = {
  MAX_CONTENT_STARTING_SIZE: 10,
  MAX_CACHE_SIZE: 100,
  MAX_CONTENT_SIZE: 40,
  WINDOW_BATCH_SLIDE: 25,
} as const;
export type DirectoryChannel = {categoryId: string; channel: Channel};
export type DirectoryMeta = Omit<ServerDetail, 'categories'> & {
  categories: {id: string; title: string; index: number; count: number}[];
};

/** Estado observable único de estructura, selección y ventana del servidor. */
export interface ChannelDirectory {
  readonly window: SlidingWindow<DirectoryChannel, DirectoryMeta>;
  readonly detail: ReadonlySignal<ServerDetail | null>;
  readonly selected: ReadonlySignal<Channel | null>;
  readonly waiting: ReadonlySignal<boolean>;
  refresh(): Promise<void>;
  move(direction: WindowDirection): Promise<void>;
  select(channelId: string): void;
  update(detail: ServerDetail): void;
  invalidate(): Promise<void>;
}

export interface ServerChannelsCacheAccess {
  removeMissing?(ids: ReadonlySet<string>): Promise<ReadonlySet<string>>;
  forServer(
    serverId: string,
    load: () => Promise<ServerDetail>,
  ): ChannelDirectory;
  remove(serverId: string): Promise<void>;
}
