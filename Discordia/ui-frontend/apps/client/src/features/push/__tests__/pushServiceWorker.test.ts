import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {runInNewContext} from 'node:vm';

const code = readFileSync(
  resolve(__dirname, '../../../../public/push-service-worker.js'),
  'utf8',
);

function setup(maxActions?: number, windows: object[] = []) {
  const handlers = new Map<string, (event: object) => void>();
  const showNotification = jest.fn();
  const openWindow = jest.fn();
  runInNewContext(code, {
    URL,
    URLSearchParams,
    self: {
      addEventListener: (name: string, handler: (event: object) => void) =>
        handlers.set(name, handler),
      registration: {showNotification},
      location: {origin: 'https://discordia.example'},
      Notification: maxActions === undefined ? undefined : {maxActions},
      clients: {openWindow, matchAll: async () => windows},
    },
  });
  function notify(data: object) {
    handlers.get('push')?.({
      data: {json: () => ({title: 'Mensaje nuevo', data})},
      waitUntil: jest.fn(),
    });
  }
  async function click(data: object, action = '') {
    const waitUntil = jest.fn();
    handlers.get('notificationclick')?.({
      action,
      notification: {data, close: jest.fn()},
      waitUntil,
    });
    await waitUntil.mock.calls[0]?.[0];
  }
  return {notify, click, showNotification, openWindow};
}

test('distingue destinatarios y entornos conservando avisos de mensajes diferentes', () => {
  const {notify, showNotification} = setup();
  notify({
    environment: 'staging',
    messageId: 'id',
    recipientUsername: 'a',
    recipientAlias: 'Alias',
    notificationGroup: 'dm:one',
  });
  notify({
    environment: 'staging',
    messageId: 'id',
    recipientUsername: 'b',
    recipientAlias: '  ',
    notificationGroup: 'dm:two',
  });
  notify({
    environment: 'production',
    messageId: 'id',
    recipientUsername: 'a',
    notificationGroup: 'dm:one',
  });
  notify({
    environment: 'staging',
    messageId: 'next',
    recipientUsername: 'a',
    notificationGroup: 'dm:one',
  });
  notify({messageId: 'id'});
  expect(showNotification.mock.calls.map(([title]) => title)).toEqual([
    'Alias · Mensaje nuevo',
    'b · Mensaje nuevo',
    'a · Mensaje nuevo',
    'a · Mensaje nuevo',
    'Mensaje nuevo',
  ]);
  expect(
    new Set(showNotification.mock.calls.map(([, options]) => options.tag)).size,
  ).toBe(4);
});

test('conserva las URLs de los avisos legados y abre Home para el multicuenta', async () => {
  const {click, openWindow} = setup();
  const dm = {scope: 'dm', conversationId: 'one'};
  await click(dm);
  await click({...dm, recipientUsername: 'b'});
  expect(openWindow.mock.calls).toEqual([
    ['/home?conversationId=one'],
    ['/home'],
  ]);
});

const callPush = {
  scope: 'call',
  callId: '2908c4e9-9c1e-4fc2-a5e1-9c943db04957',
  recipientUsername: 'nico',
  environment: 'production',
  expiresAt: '2099-12-03T12:00:00Z',
};

test('muestra las acciones soportadas y omite llamadas vencidas', () => {
  const {notify, showNotification} = setup(2);
  notify(callPush);
  notify({...callPush, expiresAt: '2000-01-01T00:00:00Z'});
  expect(showNotification).toHaveBeenCalledTimes(1);
  expect(showNotification.mock.calls[0][1].actions).toEqual([
    {action: 'join-call', title: 'Unirse'},
    {action: 'reject-call', title: 'Rechazar'},
  ]);
  const limited = setup(1);
  limited.notify(callPush);
  expect(limited.showNotification.mock.calls[0][1].actions).toHaveLength(1);
});

test('abre el modal sin confiar una acción a la URL de una pestaña nueva', async () => {
  const {notify, click, showNotification, openWindow} = setup();
  notify(callPush);
  expect(showNotification.mock.calls[0][1].actions).toBeUndefined();
  await click(callPush, 'reject-call');
  const target = new URL(
    openWindow.mock.calls[0][0],
    'https://discordia.example',
  );
  expect(target.pathname).toBe('/home');
  expect(Object.fromEntries(target.searchParams)).toEqual({
    callPushId: callPush.callId,
    callPushRecipient: 'nico',
    callPushEnvironment: 'production',
    callPushExpiresAt: callPush.expiresAt,
  });
});

test('entrega Rechazar a una pestaña abierta sin recargarla', async () => {
  const window = {
    url: 'https://discordia.example/home',
    focus: jest.fn(),
    postMessage: jest.fn(),
    navigate: jest.fn(),
  };
  const {click, openWindow} = setup(2, [window]);
  await click(callPush, 'reject-call');
  expect(window.focus).toHaveBeenCalledTimes(1);
  expect(window.postMessage).toHaveBeenCalledWith({
    type: 'discordia:incoming-call',
    data: callPush,
    action: 'reject-call',
  });
  expect(window.navigate).not.toHaveBeenCalled();
  expect(openWindow).not.toHaveBeenCalled();
});
