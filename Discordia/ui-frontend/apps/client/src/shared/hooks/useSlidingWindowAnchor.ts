import {useCallback, useEffect, useLayoutEffect, useRef} from 'react';
import type {View} from 'react-native';
import type {WindowDirection} from '../cache/SlidingWindow';

/** Mantiene una fila compartida en el mismo punto al reemplazar lotes variables. */
export function useSlidingWindowAnchor(
  ids: string[],
  batch: number,
  offset: number,
  scrollOffset: {current: number},
  scrollTo: (offset: number) => void,
  move?: (direction: WindowDirection) => Promise<void>,
) {
  const live = useRef(true);
  const nodes = useRef(new Map<string, View>());
  const pending = useRef<{
    id: string;
    y?: number;
    first?: string;
    last?: string;
  } | null>(null);
  const busy = useRef(false);
  useEffect(() => {
    live.current = true;
    return () => {
      live.current = false;
      pending.current = null;
      busy.current = false;
    };
  }, []);
  const key = ids.join('|');
  useLayoutEffect(() => {
    const anchor = pending.current;
    if (!anchor || (anchor.first === ids[0] && anchor.last === ids.at(-1)))
      return;
    pending.current = null;
    const node = nodes.current.get(anchor.id);
    if (node && anchor.y !== undefined) {
      const previousY = anchor.y;
      node.measureInWindow((_x, y) => {
        scrollTo(Math.max(0, scrollOffset.current + y - previousY));
        busy.current = false;
      });
      setTimeout(() => {
        if (!pending.current) busy.current = false;
      }, 32);
    } else busy.current = false;
  }, [key, offset, ids, scrollOffset, scrollTo]);

  const request = useCallback(
    (direction: WindowDirection) => {
      if (!move || !live.current || busy.current || ids.length === 0) return;
      busy.current = true;
      const id =
        direction === 'forward'
          ? ids[Math.min(batch, ids.length - 1)]!
          : ids[0]!;
      const anchor = {id, first: ids[0], last: ids.at(-1)} as {
        id: string;
        y?: number;
        first?: string;
        last?: string;
      };
      pending.current = anchor;
      let started = false;
      const start = () => {
        if (started || !live.current || pending.current !== anchor) return;
        started = true;
        void move(direction).finally(() => {
          setTimeout(() => {
            if (pending.current === anchor) {
              pending.current = null;
              busy.current = false;
            }
          }, 32);
        });
      };
      const node = nodes.current.get(id);
      if (node)
        node.measureInWindow((_x, y) => {
          anchor.y = y;
          start();
        });
      else start();
      // Native comunica mediciones por el bridge; el fallback también permite
      // avanzar cuando una fila acaba de desmontarse durante la actualización.
      setTimeout(start, 32);
    },
    [batch, ids, move],
  );

  return {
    request,
    setRow: (id: string, node: View | null) => {
      if (node) nodes.current.set(id, node);
      else nodes.current.delete(id);
    },
  };
}
