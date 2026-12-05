import {PeriodicEventDispatcher} from '../application/PeriodicEventDispatcher';
import {systemRealtimeScheduler} from '../data/systemRealtimeScheduler';

beforeEach(() => jest.useFakeTimers());
afterEach(() => jest.useRealTimers());

it('reinicia el plazo sin duplicar timers y al detenerse cancela los ticks pendientes', () => {
  const dispatch = jest.fn();
  const dispatcher = new PeriodicEventDispatcher(
    systemRealtimeScheduler,
    dispatch,
  );
  dispatcher.start();
  dispatcher.start();
  jest.advanceTimersByTime(299_999);
  dispatcher.reset();
  jest.advanceTimersByTime(299_999);
  expect(dispatch).not.toHaveBeenCalled();
  jest.advanceTimersByTime(1);
  expect(dispatch).toHaveBeenCalledTimes(1);
  dispatcher.stop();
  jest.advanceTimersByTime(600_000);
  expect(dispatch).toHaveBeenCalledTimes(1);
  dispatcher.start();
  jest.advanceTimersByTime(300_000);
  expect(dispatch).toHaveBeenCalledTimes(2);
  dispatcher.stop();
});

it.each([999, Number.NaN, Infinity])('rechaza el período %s', period => {
  expect(
    () =>
      new PeriodicEventDispatcher(systemRealtimeScheduler, jest.fn(), period),
  ).toThrow(RangeError);
});
