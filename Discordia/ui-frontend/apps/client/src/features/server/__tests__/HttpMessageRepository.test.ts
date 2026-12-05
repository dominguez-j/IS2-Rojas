import {
  ChannelMessagesCache,
  type ChannelMessagesStorage,
  type ChannelMessagesSnapshot,
  type ChannelMessagesCacheAccess,
} from '../../../shared/cache/ChannelMessagesCache';
import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';

import {
  HttpMessageRepository,
  toChatMessage,
} from '../data/HttpMessageRepository';
import {
  MessagingSocketError,
  type MessagingSocket,
  type ServerMessage,
} from '../data/MessagingSocket';
import {
  MessageBlockedError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../model/ServerErrors';
import type {PendingMessageRepository} from '../model/ServerRepository';

function serverMessage(overrides: Partial<ServerMessage> = {}): ServerMessage {
  return {
    id: 'm1',
    seq: 8,
    channelId: 'c1',
    author: 'lucia',
    content: 'hola',
    createdAt: new Date().toISOString(),
    editedAt: null,
    ...overrides,
  };
}

function setup(
  currentUsername: string | null = 'lucia',
  cache?: ChannelMessagesCacheAccess,
) {
  const request = jest.fn();
  const client = {request} as unknown as ApiClient;
  const socket = {
    sendMessage: jest.fn(),
    editMessage: jest.fn().mockResolvedValue(undefined),
    deleteMessage: jest.fn().mockResolvedValue(undefined),
    subscribe: jest.fn().mockReturnValue(jest.fn()),
  } as unknown as MessagingSocket;
  const pending = {
    listDirectMessages: jest.fn().mockResolvedValue([]),
  } as unknown as PendingMessageRepository;
  const repository = new HttpMessageRepository(
    client,
    socket,
    pending,
    currentUsername,
    cache,
  );
  return {repository, request, socket, pending};
}

describe('toChatMessage', () => {
  it('deriva autor, iniciales, color y hora del mensaje del servidor', () => {
    const message = toChatMessage(serverMessage({author: 'mateo'}), 'lucia');

    expect(message).toMatchObject({
      id: 'm1',
      authorId: 'mateo',
      authorName: 'mateo',
      authorInitials: 'MA',
      isCurrentUser: false,
      text: 'hola',
      seq: 8,
    });
    expect(message.time).toMatch(/^Hoy a las \d{2}:\d{2}$/);
  });

  it('marca el mensaje propio y formatea la edición', () => {
    const message = toChatMessage(
      serverMessage({author: 'lucia', editedAt: new Date().toISOString()}),
      'lucia',
    );

    expect(message.isCurrentUser).toBe(true);
    expect(message.editedAt).toMatch(/^Hoy a las \d{2}:\d{2}$/);
  });
});

describe('HttpMessageRepository', () => {
  it('pide el historial del canal y lo mapea', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [serverMessage()],
      nextBefore: 3,
      nextAfter: 8,
    });

    const page = await repository.listMessages('c1');

    expect(request).toHaveBeenCalledWith(
      Endpoints.messaging.channelMessages('c1'),
      {auth: true},
    );
    expect(page.items).toHaveLength(1);
    expect(page.items[0]).toMatchObject({id: 'm1', isCurrentUser: true});
    expect(page).toMatchObject({nextBefore: 3, nextAfter: 8});
  });

  it('pide la página anterior con el cursor before', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [serverMessage({id: 'm0', seq: 2})],
      nextBefore: 2,
      nextAfter: 8,
    });

    const page = await repository.listMessages('c1', 5);

    expect(request).toHaveBeenCalledWith(
      `${Endpoints.messaging.channelMessages('c1')}?before=5`,
      {auth: true},
    );
    expect(page.nextBefore).toBe(2);
  });

  it('busca mensajes del servidor y conserva el canal de cada resultado', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [
        serverMessage({id: 'm1', channelId: 'general', content: 'hola mundo'}),
        serverMessage({id: 'm2', channelId: 'memes', author: 'mateo'}),
      ],
      total: 2,
    });

    const results = await repository.searchMessages(
      'dv',
      'hola',
      'lucia',
      20,
      20,
    );

    expect(request).toHaveBeenCalledWith(
      Endpoints.messaging.searchMessages('dv', 'hola', 'lucia', 20, 20),
      {auth: true},
    );
    expect(results.total).toBe(2);
    expect(results.items).toHaveLength(2);
    expect(results.items[0]).toMatchObject({
      id: 'm1',
      channelId: 'general',
      text: 'hola mundo',
      isCurrentUser: true,
    });
    expect(results.items[1]).toMatchObject({id: 'm2', channelId: 'memes'});
  });

  it('carga una página alrededor de un mensaje y avanza el cursor de reconexión', async () => {
    const {repository, request, socket} = setup();
    request.mockImplementation((path: string) => {
      if (path.endsWith('before=6&limit=20')) {
        return Promise.resolve({
          items: [
            serverMessage({id: 'm4', seq: 4}),
            serverMessage({id: 'm5', seq: 5}),
            serverMessage({id: 'm6', seq: 6}),
          ],
          nextBefore: 4,
          nextAfter: 6,
        });
      }
      return Promise.resolve({
        items: [
          serverMessage({id: 'm6', seq: 6}),
          serverMessage({id: 'm7', seq: 7}),
        ],
        nextBefore: 6,
        nextAfter: 7,
      });
    });

    const page = await repository.listMessagesAround('c1', 5);

    expect(request).toHaveBeenCalledWith(
      `${Endpoints.messaging.channelMessages('c1')}?before=6&limit=20`,
      {auth: true},
    );
    expect(request).toHaveBeenCalledWith(
      `${Endpoints.messaging.channelMessages('c1')}?after=5&limit=20`,
      {auth: true},
    );
    expect(page.items.map(message => message.seq)).toEqual([4, 5, 6, 7]);
    expect(page).toMatchObject({nextBefore: 4, nextAfter: 7, hasNewer: false});

    repository.subscribeToMessages('c1', jest.fn());
    expect(socket.subscribe).toHaveBeenCalledWith(
      'c1',
      expect.any(Function),
      7,
      undefined,
    );
  });

  it('carga los mensajes posteriores y avisa si quedan más', async () => {
    const {repository, request, socket} = setup();
    request.mockResolvedValue({
      items: Array.from({length: 20}, (_, index) =>
        serverMessage({
          id: `next-${index}`,
          seq: 100 + index,
        }),
      ),
      nextBefore: 100,
      nextAfter: 149,
    });

    const page = await repository.listMessagesAfter('c1', 99);

    expect(request).toHaveBeenCalledWith(
      `${Endpoints.messaging.channelMessages('c1')}?after=99&limit=20`,
      {auth: true},
    );
    expect(page.items).toHaveLength(20);
    expect(page.hasNewer).toBe(true);

    repository.subscribeToMessages('c1', jest.fn());
    expect(socket.subscribe).toHaveBeenCalledWith(
      'c1',
      expect.any(Function),
      119,
      undefined,
    );
  });

  it('descarta resultados sin canal', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [serverMessage({channelId: undefined})],
      total: 1,
    });

    expect(await repository.searchMessages('dv', 'hola')).toEqual({
      items: [],
      total: 1,
    });
  });

  it('suscribe con el afterSeq de la última página cargada', async () => {
    const {repository, request, socket} = setup();
    request.mockResolvedValue({items: [], nextBefore: null, nextAfter: 8});
    await repository.listMessages('c1');
    const onEvent = jest.fn();

    repository.subscribeToMessages('c1', onEvent);

    expect(socket.subscribe).toHaveBeenCalledWith(
      'c1',
      expect.any(Function),
      8,
      undefined,
    );
  });

  it('suscribe con el afterChangeSeq de la última página cargada', async () => {
    const {repository, request, socket} = setup();
    request.mockResolvedValue({
      items: [serverMessage({seq: 8, changeSeq: 10})],
      nextBefore: 8,
      nextAfter: 8,
      nextChangeSeq: 12,
    });
    await repository.listMessages('c1');

    repository.subscribeToMessages('c1', jest.fn());

    expect(socket.subscribe).toHaveBeenCalledWith(
      'c1',
      expect.any(Function),
      8,
      12,
    );
  });

  it('no mueve el cursor de reconexión al pedir páginas anteriores', async () => {
    const {repository, request, socket} = setup();
    request
      .mockResolvedValueOnce({items: [], nextBefore: 5, nextAfter: 8})
      .mockResolvedValueOnce({items: [], nextBefore: null, nextAfter: 2});
    await repository.listMessages('c1');
    await repository.listMessages('c1', 5);

    repository.subscribeToMessages('c1', jest.fn());

    expect(socket.subscribe).toHaveBeenCalledWith(
      'c1',
      expect.any(Function),
      8,
      undefined,
    );
  });

  it('traduce los eventos del socket a eventos del dominio', async () => {
    const {repository, socket} = setup();
    const onEvent = jest.fn();
    repository.subscribeToMessages('c1', onEvent);
    const socketHandler = (socket.subscribe as jest.Mock).mock
      .calls[0]?.[1] as (event: unknown) => void;

    socketHandler({type: 'created', message: serverMessage({author: 'mateo'})});
    socketHandler({
      type: 'updated',
      message: serverMessage({
        content: 'corregido',
        editedAt: new Date().toISOString(),
      }),
    });
    socketHandler({type: 'deleted', messageId: 'm1', seq: 9});
    socketHandler({type: 'resync_required'});

    expect(onEvent).toHaveBeenCalledWith({
      type: 'created',
      message: expect.objectContaining({
        authorId: 'mateo',
        isCurrentUser: false,
      }),
    });
    expect(onEvent).toHaveBeenCalledWith({
      type: 'updated',
      message: expect.objectContaining({
        text: 'corregido',
        editedAt: expect.stringMatching(/^Hoy a las \d{2}:\d{2}$/),
      }),
    });
    expect(onEvent).toHaveBeenCalledWith({type: 'deleted', messageId: 'm1'});
    expect(onEvent).toHaveBeenCalledWith({type: 'resync'});
  });

  it('envía por el socket y completa el autor propio si falta', async () => {
    const {repository, socket} = setup();
    (socket.sendMessage as jest.Mock).mockResolvedValue(
      serverMessage({author: ''}),
    );

    const message = await repository.sendMessage('c1', 'hola');

    expect(socket.sendMessage).toHaveBeenCalledWith('c1', 'hola');
    expect(message).toMatchObject({authorId: 'lucia', isCurrentUser: true});
  });

  it('traduce el bloqueo por palabra prohibida a un error de dominio', async () => {
    const {repository, socket} = setup();
    (socket.sendMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError(
        'Tu mensaje contiene una palabra no permitida.',
        'blocked_word',
      ),
    );

    await expect(repository.sendMessage('c1', 'hola')).rejects.toBeInstanceOf(
      MessageBlockedError,
    );
  });

  it('elimina por el socket', async () => {
    const {repository, socket} = setup();

    await repository.deleteMessage('c1', 'm1');

    expect(socket.deleteMessage).toHaveBeenCalledWith('m1');
  });

  it('traduce el rechazo por permisos a un error de dominio', async () => {
    const {repository, socket} = setup();
    (socket.deleteMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('sin permiso', 'forbidden'),
    );

    await expect(repository.deleteMessage('c1', 'm1')).rejects.toBeInstanceOf(
      MessageDeleteForbiddenError,
    );
  });

  it('propaga los demás errores del socket sin traducirlos', async () => {
    const {repository, socket} = setup();
    (socket.deleteMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('no existe', 'not_found'),
    );

    await expect(repository.deleteMessage('c1', 'm1')).rejects.toMatchObject({
      message: 'no existe',
      code: 'not_found',
    });
  });

  it('edita por el socket', async () => {
    const {repository, socket} = setup();

    await repository.editMessage('c1', 'm1', 'editado');

    expect(socket.editMessage).toHaveBeenCalledWith('m1', 'editado');
  });

  it('traduce el rechazo de una edición ajena a un error de dominio', async () => {
    const {repository, socket} = setup();
    (socket.editMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('solo el autor', 'forbidden'),
    );

    await expect(
      repository.editMessage('c1', 'm1', 'editado'),
    ).rejects.toBeInstanceOf(MessageEditForbiddenError);
  });

  it('propaga los demás errores de la edición sin traducirlos', async () => {
    const {repository, socket} = setup();
    (socket.editMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('vacío', 'invalid_payload'),
    );

    await expect(repository.editMessage('c1', 'm1', ' ')).rejects.toMatchObject(
      {message: 'vacío', code: 'invalid_payload'},
    );
  });

  it('delega los MD en el mock pendiente', async () => {
    const {repository, pending} = setup();

    await repository.listDirectMessages();

    expect(pending.listDirectMessages).toHaveBeenCalled();
  });
});

describe('persistencia del historial', () => {
  function cache() {
    return {
      peek: jest.fn().mockReturnValue(null),
      get: jest.fn().mockResolvedValue({
        items: [serverMessage()],
        nextBefore: 3,
        nextAfter: 8,
      }),
      replace: jest.fn().mockResolvedValue(undefined),
      mergeOlder: jest.fn().mockResolvedValue(undefined),
      upsert: jest.fn().mockResolvedValue(undefined),
      edit: jest.fn().mockResolvedValue(undefined),
      deleteMessage: jest.fn().mockResolvedValue(undefined),
      remove: jest.fn().mockResolvedValue(undefined),
    };
  }

  it('lee la caché sin HTTP y persiste páginas iniciales y anteriores por separado', async () => {
    const storage = cache();
    const {repository, request} = setup('lucia', storage);
    expect((await repository.getCachedMessages('c1'))?.items[0]?.authorId).toBe(
      'lucia',
    );
    expect(request).not.toHaveBeenCalled();
    const page = {items: [serverMessage()], nextBefore: 3, nextAfter: 8};
    request.mockResolvedValue(page);
    await repository.listMessages('c1');
    await repository.listMessages('c1', 3);
    expect(storage.replace).toHaveBeenCalledWith('c1', page);
    expect(storage.mergeOlder).toHaveBeenCalledWith('c1', page);
  });

  it.each([403, 404])(
    'elimina la copia y traduce la revocación HTTP %s',
    async status => {
      const storage = cache();
      const {repository, request} = setup('lucia', storage);
      request.mockRejectedValue(new ApiError(status, {}));
      await expect(repository.listMessages('c1')).rejects.toMatchObject({
        name: 'MessageHistoryUnavailableError',
      });
      expect(storage.remove).toHaveBeenCalledWith('c1');
    },
  );

  it('un fallo de la caché no impide mostrar mensajes remotos', async () => {
    const storage = cache();
    storage.replace.mockRejectedValueOnce(new Error('quota'));
    const {repository, request} = setup('lucia', storage);
    request.mockResolvedValue({
      items: [serverMessage()],
      nextBefore: null,
      nextAfter: 8,
    });
    expect((await repository.listMessages('c1')).items).toHaveLength(1);
  });

  it('persiste altas y modificaciones por WS y confirmaciones de envío, edición y baja', async () => {
    const storage = cache();
    const {repository, socket} = setup('lucia', storage);
    repository.subscribeToMessages('c1', jest.fn());
    const callback = (socket.subscribe as jest.Mock).mock.calls[0]![1];
    callback({type: 'created', message: serverMessage()});
    callback({type: 'updated', message: serverMessage({content: 'Edited'})});
    callback({type: 'deleted', messageId: 'm1', seq: 9});
    expect(storage.upsert).toHaveBeenCalledTimes(2);
    expect(storage.deleteMessage).toHaveBeenCalledWith('c1', 'm1', 9);
    (socket.sendMessage as jest.Mock).mockResolvedValue(
      serverMessage({id: 'm2'}),
    );
    await repository.sendMessage('c1', 'hola');
    await repository.editMessage('c1', 'm2', 'nuevo');
    await repository.deleteMessage('c1', 'm2');
    expect(storage.upsert).toHaveBeenCalledWith(
      'c1',
      expect.objectContaining({id: 'm2'}),
    );
    expect(storage.edit).toHaveBeenCalledWith('c1', 'm2', 'nuevo');
    expect(storage.deleteMessage).toHaveBeenCalledWith('c1', 'm2');
  });
});

it('un historial vacío autoritativo elimina el cursor anterior de la suscripción', async () => {
  const {repository, request, socket} = setup();
  request
    .mockResolvedValueOnce({
      items: [serverMessage()],
      nextBefore: null,
      nextAfter: 8,
    })
    .mockResolvedValueOnce({items: [], nextBefore: null, nextAfter: null});
  await repository.listMessages('c1');
  await repository.listMessages('c1');
  repository.subscribeToMessages('c1', jest.fn());
  expect(socket.subscribe).toHaveBeenCalledWith(
    'c1',
    expect.any(Function),
    undefined,
    undefined,
  );
});

it('ofrece cincuenta mensajes iniciales y permite pedir el resto al disco antes del cursor', async () => {
  const entries = new Map<string, ChannelMessagesSnapshot>();
  const storage: ChannelMessagesStorage = {
    get: async key => entries.get(key),
    put: async (key, value) => {
      entries.set(key, value);
    },
    remove: async key => {
      entries.delete(key);
    },
  };
  const cache = new ChannelMessagesCache(storage).forAccount('lucia');
  const items = Array.from({length: 100}, (_, i) =>
    serverMessage({id: 'm' + (i + 1), seq: i + 1}),
  );
  await cache.replace('c1', {items, nextBefore: null, nextAfter: 100});
  const {repository, request} = setup('lucia', cache);
  expect(repository.peekMessages('c1')?.items).toHaveLength(50);
  expect(repository.peekMessages('c1')?.items[0]?.seq).toBe(51);
  expect((await repository.getCachedMessages('c1'))?.items).toHaveLength(50);
  expect((await repository.getCachedMessages('c1', 71))?.items).toHaveLength(
    30,
  );
  expect(await repository.getCachedMessages('c1', 1)).toBeNull();
  expect(request).not.toHaveBeenCalled();
});

it('comparte la ventana de mensajes entre repositorios y aplica eventos sin duplicar el estado', async () => {
  const entries = new Map<string, ChannelMessagesSnapshot>();
  const storage: ChannelMessagesStorage = {
    get: async key => entries.get(key),
    put: async (key, value) => {
      entries.set(key, value);
    },
    remove: async key => {
      entries.delete(key);
    },
  };
  const cache = new ChannelMessagesCache(storage).forAccount('lucia');
  await cache.replace('c1', {
    items: Array.from({length: 200}, (_, i) =>
      serverMessage({id: 'msg' + (i + 1), seq: i + 1}),
    ),
    nextBefore: 1,
    nextAfter: 200,
  });
  const first = setup('lucia', cache);
  const second = setup('lucia', cache);
  const window = first.repository.messageWindow('c1');
  expect(second.repository.messageWindow('c1')).toBe(window);
  expect(first.repository.peekMessages('c1')?.items).toBe(window.value.items);
  const release = window.retain();
  first.repository.subscribeToMessages('c1', jest.fn());
  const event = (first.socket.subscribe as jest.Mock).mock.calls[0]![1];
  event({type: 'created', message: serverMessage({id: 'msg201', seq: 201})});
  expect(window.value.items.at(-1)?.id).toBe('msg201');
  event({
    type: 'updated',
    message: serverMessage({id: 'msg201', seq: 201, content: 'Editado'}),
  });
  expect(second.repository.peekMessages('c1')?.items.at(-1)?.text).toBe(
    'Editado',
  );
  event({type: 'deleted', messageId: 'msg201', seq: 202});
  expect(window.value.items.some(message => message.id === 'msg201')).toBe(
    false,
  );
  expect(window.value.items.length).toBeLessThanOrEqual(100);
  release();
});

it('conserva el adjunto del historial HTTP de un canal', async () => {
  const {repository, request} = setup();
  const attachment = {
    uploadId: '55555555-5555-4555-8555-555555555555',
    filename: 'informe.pdf',
    status: 'pending' as const,
  };
  request.mockResolvedValue({
    items: [serverMessage({content: '', attachment})],
    nextBefore: null,
    nextAfter: 8,
  });
  await expect(repository.listMessages('c1')).resolves.toMatchObject({
    items: [{text: '', attachment}],
  });
});
