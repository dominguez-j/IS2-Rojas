import {ApiError} from '@discordia/api-client';
import {
  changeAccountPushPause,
  syncAccountPush,
  type AccountPushAssociation,
} from '../data/AccountPushRepository';
import {MockAccountPushService} from '../data/MockAccountPushService';

const day = 24 * 60 * 60 * 1000;
const started = Date.parse('2026-11-26T10:00:00Z');
const destination = {
  id: 'device',
  platform: 'android' as const,
  token: 'token-1',
};

function setup() {
  let now = started;
  const service = new MockAccountPushService(() => now);
  const controller = new AbortController();
  const {signal} = controller;
  const a = service.forAccount('a');
  const b = service.forAccount('b');
  return {
    a,
    b,
    controller,
    signal,
    advance: (days: number) => {
      now += days * day;
    },
    sync: (repo: typeof a, input = destination) =>
      syncAccountPush(repo, input, signal, now),
  };
}

test('A y B comparten destino, conservan versiones propias y no renuevan antes de tiempo', async () => {
  const {a, b, signal, sync} = setup();
  const first = await sync(a);
  const second = await sync(b);
  expect(first).toEqual({
    etag: expect.any(String),
    expiresAt: new Date(started + 15 * day).toISOString(),
    paused: false,
  });
  expect(first?.etag).not.toBe(second?.etag);
  const renew = jest.spyOn(b, 'renew');
  expect(await sync(b)).toEqual(second);
  expect(renew).not.toHaveBeenCalled();
  await sync(a, {...destination, token: 'token-2'});
  expect(await a.read(destination.id, signal)).toEqual(first);
  expect(await b.read(destination.id, signal)).toEqual(second);
  await expect(
    sync(b, {...destination, id: 'other', token: 'token-2'}),
  ).rejects.toMatchObject({status: 409});
  expect(await b.read('other', signal)).toBeNull();
});

test('pausar A conserva su vencimiento y B solo se renueva al volver a usar B', async () => {
  const {a, b, signal, sync, advance} = setup();
  const first = (await sync(a))!;
  const second = (await sync(b))!;
  const paused = (await changeAccountPushPause(
    a,
    destination,
    first,
    true,
    signal,
  ))!;
  expect(paused).toMatchObject({paused: true, expiresAt: first.expiresAt});
  expect(paused.etag).not.toBe(first.etag);
  advance(16);
  expect(await sync(a)).toEqual(paused);
  expect(await b.read(destination.id, signal)).toEqual(second);
  expect(await sync(b)).toEqual({
    etag: expect.any(String),
    expiresAt: new Date(started + 31 * day).toISOString(),
    paused: false,
  });
  expect(await a.read(destination.id, signal)).toEqual(paused);
});

test('reanudar una asociación vencida confirma la pausa y renueva en la misma cuenta', async () => {
  jest.spyOn(Date, 'now').mockReturnValue(started + 16 * day);
  try {
    const {a, b, signal, sync, advance} = setup();
    const old = (await sync(a))!;
    const independent = await sync(b);
    const paused = (await changeAccountPushPause(
      a,
      destination,
      old,
      true,
      signal,
    ))!;
    advance(16);
    expect(
      await changeAccountPushPause(a, destination, paused, false, signal),
    ).toMatchObject({
      paused: false,
      expiresAt: new Date(started + 31 * day).toISOString(),
    });
    expect(await b.read(destination.id, signal)).toEqual(independent);
  } finally {
    jest.restoreAllMocks();
  }
});

test('reconcilia un 412 de la asociación activa y conserva la pausa que llegó en paralelo', async () => {
  const {a, b, signal, sync, advance} = setup();
  const first = (await sync(a))!;
  const second = await sync(b);
  advance(15);
  const read = jest.spyOn(a, 'read');
  const renew = jest.spyOn(a, 'renew').mockImplementationOnce(async () => {
    await a.setPaused(destination.id, first.etag, true, signal);
    throw new ApiError(412, undefined);
  });
  expect(await sync(a)).toMatchObject({
    paused: true,
    expiresAt: first.expiresAt,
  });
  expect(renew).toHaveBeenCalledTimes(1);
  expect(read).toHaveBeenCalledTimes(2);
  expect(await b.read(destination.id, signal)).toEqual(second);
});

test('relee un ETag viejo al pausar y limita un segundo rechazo a un solo reintento', async () => {
  const {a, signal, sync} = setup();
  const previous = (await sync(a))!;
  const latest = await a.renew(destination.id, previous.etag, signal);
  const pause = jest.spyOn(a, 'setPaused');
  const paused = (await changeAccountPushPause(
    a,
    destination,
    previous,
    true,
    signal,
  ))!;
  expect(paused).toMatchObject({paused: true});
  expect(pause.mock.calls.map(call => call[1])).toEqual([
    previous.etag,
    latest.etag,
  ]);
  pause.mockClear().mockRejectedValue(new ApiError(412, undefined));
  await expect(
    changeAccountPushPause(a, destination, paused, false, signal),
  ).rejects.toMatchObject({status: 412});
  expect(pause).toHaveBeenCalledTimes(2);
});

test('descarta una respuesta tardía cuando se cambia de cuenta', async () => {
  const {a, b, controller, sync} = setup();
  let reply: ((value: AccountPushAssociation) => void) | undefined;
  const renew = jest.spyOn(a, 'renew').mockImplementation(
    () =>
      new Promise(resolve => {
        reply = resolve;
      }),
  );
  const result = sync(a);
  await Promise.resolve();
  await Promise.resolve();
  expect(renew).toHaveBeenCalledTimes(1);
  controller.abort();
  reply?.({
    etag: '"a"',
    expiresAt: new Date(started + day).toISOString(),
    paused: false,
  });
  expect(await result).toBeNull();
  expect(await b.read(destination.id, new AbortController().signal)).toBeNull();
});

test('la identidad física web es el endpoint aunque cambie la serialización o las claves', async () => {
  const {a, b, signal} = setup();
  const original = {
    id: 'web-device',
    platform: 'web' as const,
    token: JSON.stringify({
      endpoint: 'https://push.example/one',
      keys: {p256dh: 'first'},
    }),
  };
  const changed = {
    ...original,
    token: JSON.stringify({
      keys: {p256dh: 'rotated'},
      endpoint: 'https://push.example/one',
    }),
  };
  const first = await syncAccountPush(a, original, signal, started);
  await expect(
    syncAccountPush(b, {...changed, id: 'other-device'}, signal, started),
  ).rejects.toMatchObject({status: 409});
  expect(await syncAccountPush(b, changed, signal, started)).not.toEqual(first);
  expect(await a.read(original.id, signal)).toEqual(first);
});
