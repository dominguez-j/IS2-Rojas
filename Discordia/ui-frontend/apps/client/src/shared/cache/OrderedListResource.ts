import {signal} from '@preact/signals-react';
import {
  SlidingWindow,
  type WindowDirection,
  type WindowLimits,
} from './SlidingWindow';

export type ListSnapshot<T> = {items: T[]; offset: number; total: number};
export type OrderedListSource<T> = {
  read(): Promise<ListSnapshot<T> | null>;
  load(): Promise<T[]>;
  save(snapshot: ListSnapshot<T>): Promise<void>;
  remove(): Promise<void>;
  isAccessError(error: unknown): boolean;
  confirmed?(items: T[]): void;
};

/** Una ventana observable; disco y red no retienen otra lista completa en RAM. */
export class OrderedListResource<T> {
  readonly window: SlidingWindow<T, Record<string, never>>;
  readonly waiting = signal(false);
  private revision = 0;
  private inFlight: Promise<T[]> | null = null;
  private writes: Promise<void> = Promise.resolve();

  constructor(
    readonly limits: WindowLimits,
    private source: OrderedListSource<T>,
    key: (item: T) => string,
    equal: (a: T, b: T) => boolean,
  ) {
    this.window = new SlidingWindow(limits, key, equal);
  }

  configure(source: OrderedListSource<T>): void {
    this.source = source;
  }

  refresh(): Promise<void> {
    const current = this.window.value;
    return this.request(
      current.offset,
      Math.max(current.items.length, this.limits.MAX_CONTENT_STARTING_SIZE),
    );
  }

  move(direction: WindowDirection): Promise<void> {
    const target = this.window.target(direction);
    return target
      ? this.request(target.offset, target.count)
      : Promise.resolve();
  }

  async invalidate(): Promise<void> {
    this.revision += 1;
    this.inFlight = null;
    this.window.clear();
    this.waiting.value = false;
    this.writes = this.writes
      .catch(() => undefined)
      .then(() => this.source.remove())
      .catch(() => undefined);
    await this.writes;
  }

  removeWhere(predicate: (item: T) => boolean): void {
    const current = this.window.value;
    const items = current.items.filter(item => !predicate(item));
    this.window.publish(
      items,
      {},
      current.offset,
      current.total - (current.items.length - items.length),
    );
  }

  private load(): Promise<T[]> {
    if (this.inFlight) return this.inFlight;
    const request = Promise.resolve()
      .then(() => this.source.load())
      .finally(() => {
        if (this.inFlight === request) this.inFlight = null;
      });
    this.inFlight = request;
    return request;
  }

  private publish(
    snapshot: ListSnapshot<T>,
    offset: number,
    count: number,
  ): boolean {
    const start = Math.min(
      offset,
      Math.max(snapshot.offset, snapshot.total - count),
    );
    if (
      snapshot.total &&
      (start < snapshot.offset ||
        start >= snapshot.offset + snapshot.items.length)
    )
      return false;
    this.window.publish(
      snapshot.items.slice(
        start - snapshot.offset,
        start - snapshot.offset + count,
      ),
      {},
      start,
      snapshot.total,
    );
    return true;
  }

  private async request(offset: number, count: number): Promise<void> {
    const revision = ++this.revision;
    let authoritative = false;
    let finished = false;
    const current = () => revision === this.revision;
    const visible = this.window.value;
    this.waiting.value =
      !visible.meta ||
      offset !== visible.offset ||
      count > visible.items.length;
    this.window.store.startLoading();
    void this.source
      .read()
      .then(snapshot => {
        if (!snapshot || !current() || authoritative) return;
        if (this.publish(snapshot, offset, count)) {
          this.waiting.value =
            !finished &&
            this.window.value.items.length <
              Math.min(count, snapshot.total - offset);
        }
      })
      .catch(() => undefined);
    try {
      const items = await this.load();
      if (!current()) return;
      authoritative = true;
      this.publish({items, offset: 0, total: items.length}, offset, count);
      this.source.confirmed?.(items);
      const snapshot = {items, offset: 0, total: items.length};
      this.writes = this.writes
        .catch(() => undefined)
        .then(async () => {
          if (current()) await this.source.save(snapshot);
        })
        .catch(() => undefined);
    } catch (error) {
      if (!current()) return;
      if (this.source.isAccessError(error)) {
        authoritative = true;
        void this.invalidate();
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
}
