import {act, renderHook} from '@testing-library/react-native';
import type {View} from 'react-native';
import {useSlidingWindowAnchor} from '../useSlidingWindowAnchor';

it('mantiene una fila del solapamiento en la misma posición al intercambiar un lote', async () => {
  const scrollOffset = {current: 600};
  const scrollTo = jest.fn();
  const move = jest.fn().mockReturnValue(new Promise(() => {}));
  let y = 50;
  const node = {
    measureInWindow: (callback: (x: number, y: number) => void) =>
      callback(0, y),
  } as unknown as View;
  const {result, rerender} = await renderHook(
    ({start}: {start: number}) =>
      useSlidingWindowAnchor(
        Array.from({length: 40}, (_, i) => '' + (start + i)),
        25,
        start,
        scrollOffset,
        scrollTo,
        move,
      ),
    {initialProps: {start: 0}},
  );
  await act(async () => {
    result.current.setRow('25', node);
    result.current.request('forward');
  });
  expect(move).toHaveBeenCalledWith('forward');
  y = -30;
  await rerender({start: 25});
  expect(scrollTo).toHaveBeenCalledWith(520);
});

it('un callback de medición tardío no inicia I/O después de desmontar', async () => {
  jest.useFakeTimers();
  const move = jest.fn().mockResolvedValue(undefined);
  const node = {measureInWindow: jest.fn()} as unknown as View;
  const {result, unmount} = await renderHook(() =>
    useSlidingWindowAnchor(['a', 'b'], 1, 0, {current: 0}, jest.fn(), move),
  );
  await act(async () => {
    result.current.setRow('b', node);
    result.current.request('forward');
  });
  await unmount();
  await act(async () => {
    jest.advanceTimersByTime(50);
  });
  expect(move).not.toHaveBeenCalled();
  jest.useRealTimers();
});
