import {Store} from '../repository/store';

export type WindowDirection = 'forward' | 'backward';
export type WindowSnapshot<T, M> = {
  items: T[];
  offset: number;
  total: number;
  meta: M | null;
};
export type WindowLimits = {
  MAX_CONTENT_STARTING_SIZE: number;
  MAX_CACHE_SIZE: number;
  MAX_CONTENT_SIZE: number;
  WINDOW_BATCH_SLIDE: number;
  CACHE_SIZE_UNIT?: 'entries' | 'bytes';
};

/**
 * Estado canónico acotado de una lista ordenada. Los consumidores leen este
 * mismo store; las respuestas externas se reconcilian por ID, sin copias de UI.
 */
export class SlidingWindow<T, M> {
  private users = 0;
  get active(): boolean {
    return this.users > 0;
  }
  retain(): () => void {
    this.users += 1;
    let released = false;
    return () => {
      if (!released) {
        released = true;
        this.users -= 1;
      }
    };
  }

  readonly store: Store<WindowSnapshot<T, M>, unknown>;
  constructor(
    readonly limits: WindowLimits,
    private readonly key: (item: T) => string,
    private readonly equal: (left: T, right: T) => boolean,
    initial?: WindowSnapshot<T, M>,
  ) {
    if (
      limits.MAX_CONTENT_STARTING_SIZE < 1 ||
      limits.MAX_CONTENT_STARTING_SIZE > limits.MAX_CONTENT_SIZE ||
      limits.WINDOW_BATCH_SLIDE < 1 ||
      (limits.CACHE_SIZE_UNIT !== 'bytes' &&
        limits.MAX_CONTENT_SIZE > limits.MAX_CACHE_SIZE)
    )
      throw new RangeError('Límites de ventana inválidos.');
    this.store = new Store(
      initial ?? {items: [], offset: 0, total: 0, meta: null},
    );
  }

  get value(): WindowSnapshot<T, M> {
    return this.store.value.value!;
  }

  publish(
    items: T[],
    meta: M,
    offset: number,
    total: number,
  ): WindowSnapshot<T, M> {
    const previous = new Map(
      this.value.items.map(item => [this.key(item), item]),
    );
    const unique = [
      ...new Map(items.map(item => [this.key(item), item])).values(),
    ].slice(0, this.limits.MAX_CONTENT_SIZE);
    const reconciled = unique.map(item => {
      const old = previous.get(this.key(item));
      return old && this.equal(old, item) ? old : item;
    });
    const snapshot = {items: reconciled, meta, offset, total};
    this.store.pushValue(snapshot);
    return snapshot;
  }

  target(direction: WindowDirection): {offset: number; count: number} | null {
    const current = this.value;
    if (direction === 'backward') {
      if (current.offset === 0) return null;
      const offset = Math.max(
        0,
        current.offset - this.limits.WINDOW_BATCH_SLIDE,
      );
      return {
        offset,
        count: Math.min(
          this.limits.MAX_CONTENT_SIZE,
          current.items.length + current.offset - offset,
        ),
      };
    }
    if (current.offset + current.items.length >= current.total) return null;
    const count = Math.min(
      this.limits.MAX_CONTENT_SIZE,
      current.items.length + this.limits.WINDOW_BATCH_SLIDE,
    );
    const offset =
      current.offset +
      Math.max(
        0,
        current.items.length +
          this.limits.WINDOW_BATCH_SLIDE -
          this.limits.MAX_CONTENT_SIZE,
      );
    return {offset, count};
  }

  clear(): void {
    this.store.pushValue({items: [], offset: 0, total: 0, meta: null});
    this.store.finishLoading();
  }
}
