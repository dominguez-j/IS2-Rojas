import {Subject} from 'rxjs';
import type {PresenceStatus} from '@discordia/contracts';

import {PresenceDirectory} from '../application/PresenceDirectory';
import type {
  RealtimeConnectionState,
  RealtimeEventSource,
  RealtimeFrame,
} from '../model/RealtimeEventSource';

function setup(
  answer: (names: readonly string[]) => Record<string, PresenceStatus>,
) {
  const frames$ = new Subject<RealtimeFrame>();
  const connectionState$ = new Subject<RealtimeConnectionState>();
  const source = {frames$, connectionState$} as unknown as RealtimeEventSource;
  const query = jest.fn(async (names: readonly string[]) => answer(names));
  const directory = new PresenceDirectory(source, query, 10);
  return {directory, query, frames$, connectionState$};
}

const flush = async () => {
  jest.advanceTimersByTime(10);
  await Promise.resolve();
  await Promise.resolve();
};

beforeEach(() => jest.useFakeTimers());
afterEach(() => jest.useRealTimers());

describe('PresenceDirectory', () => {
  it('consulta en un lote a los usuarios nuevos y publica sus estados', async () => {
    const {directory, query} = setup(names =>
      Object.fromEntries(names.map(name => [name, 'online'])),
    );

    directory.retain(['Ana', 'bruno']);
    directory.retain(['ana']);
    await flush();

    expect(query).toHaveBeenCalledTimes(1);
    expect(query).toHaveBeenCalledWith(['ana', 'bruno']);
    expect(directory.statuses.value.get('ana')).toBe('online');
  });

  it('vuelve a consultar solo al usuario del aviso, si todavía interesa', async () => {
    let status: PresenceStatus = 'online';
    const {directory, query, frames$} = setup(names =>
      Object.fromEntries(names.map(name => [name, status])),
    );
    const release = directory.retain(['ana']);
    await flush();

    status = 'idle';
    frames$.next({type: 'presence-refresh', username: 'Ana'});
    await flush();
    expect(query).toHaveBeenLastCalledWith(['ana']);
    expect(directory.statuses.value.get('ana')).toBe('idle');

    release();
    frames$.next({type: 'presence-refresh', username: 'ana'});
    frames$.next({type: 'thumbnail-refresh', username: 'ana'});
    await flush();
    expect(query).toHaveBeenCalledTimes(2);
  });

  it('al conectarse pide a todos y una falla conserva lo último conocido', async () => {
    let fail = false;
    const {directory, query, connectionState$} = setup(names => {
      if (fail) throw new Error('socket caído');
      return Object.fromEntries(names.map(name => [name, 'do-not-disturb']));
    });
    directory.retain(['ana', 'bruno']);
    await flush();

    fail = true;
    connectionState$.next({status: 'ready', generation: 2});
    await flush();

    expect(query).toHaveBeenCalledTimes(2);
    expect(directory.statuses.value.get('bruno')).toBe('do-not-disturb');
  });

  it('parte los pedidos en lotes de 100 y deja de consultar al cerrarse', async () => {
    const {directory, query} = setup(() => ({}));
    directory.retain(Array.from({length: 150}, (_, i) => `user${i}`));
    await flush();
    expect(query.mock.calls.map(([names]) => names.length)).toEqual([100, 50]);

    directory.dispose();
    directory.retain(['ana']);
    await flush();
    expect(query).toHaveBeenCalledTimes(2);
  });
});
