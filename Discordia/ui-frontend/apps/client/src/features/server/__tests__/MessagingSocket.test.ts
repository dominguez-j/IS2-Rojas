import {MessagingSocket, toWebSocketUrl} from '../data/MessagingSocket';
import type {
  MessagingSocketOptions,
  ServerMessage,
  WebSocketLike,
} from '../data/MessagingSocket';

class FakeWebSocket implements WebSocketLike {
  static instances: FakeWebSocket[] = [];

  readonly sent: string[] = [];
  closed: {code?: number; reason?: string} | null = null;
  onopen: (() => void) | null = null;
  onmessage: ((event: {data: unknown}) => void) | null = null;
  onclose: ((event: {code: number}) => void) | null = null;
  onerror: ((event: unknown) => void) | null = null;

  constructor(readonly url: string) {
    FakeWebSocket.instances.push(this);
  }

  send(data: string): void {
    this.sent.push(data);
  }

  close(code?: number, reason?: string): void {
    this.closed = {code, reason};
    this.onclose?.({code: code ?? 1000});
  }

  emit(frame: unknown): void {
    this.onmessage?.({data: JSON.stringify(frame)});
  }

  emitReady(): void {
    this.emit({type: 'ready', username: 'lucia'});
  }

  serverClose(code: number): void {
    this.onclose?.({code});
  }

  frames(): Record<string, unknown>[] {
    return this.sent.map(data => JSON.parse(data) as Record<string, unknown>);
  }
}

function setup(overrides: Partial<MessagingSocketOptions> = {}) {
  FakeWebSocket.instances = [];
  const refreshSession = jest.fn().mockResolvedValue(undefined);
  const socket = new MessagingSocket({
    baseUrl: 'https://gateway.example',
    getAccessToken: () => 'token-1',
    refreshSession,
    createSocket: url => new FakeWebSocket(url),
    createNonce: () => 'nonce-1',
    reconnectDelayMs: () => 0,
    sendTimeoutMs: 1000,
    ...overrides,
  });
  return {socket, refreshSession};
}

function serverMessage(overrides: Partial<ServerMessage> = {}): ServerMessage {
  return {
    id: 'm1',
    seq: 8,
    channelId: 'c1',
    author: 'lucia',
    content: 'hola',
    createdAt: '2026-10-09T12:00:00.000Z',
    editedAt: null,
    mentions: [],
    ...overrides,
  };
}

const flush = () => new Promise(resolve => setTimeout(resolve, 0));

describe('toWebSocketUrl', () => {
  it('convierte http/https a ws/wss y codifica el token', () => {
    expect(toWebSocketUrl('http://localhost:8080', 'a b')).toBe(
      'ws://localhost:8080/api/v1/ws?access_token=a%20b',
    );
    expect(toWebSocketUrl('https://gateway.example/', 't')).toBe(
      'wss://gateway.example/api/v1/ws?access_token=t',
    );
  });
});

describe('MessagingSocket', () => {
  it('conecta al suscribirse y pide el delta desde afterSeq', () => {
    const {socket} = setup();

    socket.subscribe('c1', jest.fn(), 7);

    const ws = FakeWebSocket.instances[0]!;
    expect(ws.url).toBe('wss://gateway.example/api/v1/ws?access_token=token-1');
    ws.emitReady();
    expect(ws.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 7},
    ]);
  });

  it('pide altas y cambios de mensajes viejos con los dos cursores', () => {
    const {socket} = setup();

    socket.subscribe('c1', jest.fn(), 7, 12);

    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    expect(ws.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 7, afterChangeSeq: 12},
    ]);
  });

  it('avanza el cursor de cambios con una edición sin mover el de altas', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7, 12);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();

    first.emit({
      type: 'message.updated',
      message: serverMessage({seq: 3, changeSeq: 13, content: 'corregido'}),
    });
    first.serverClose(1006);
    await flush();

    const second = FakeWebSocket.instances[1]!;
    second.emitReady();
    expect(second.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 7, afterChangeSeq: 13},
    ]);
  });

  it('avanza el cursor de cambios con un borrado', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7, 12);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();

    first.emit({
      type: 'message.deleted',
      messageId: 'm1',
      channelId: 'c1',
      seq: 8,
      changeSeq: 14,
    });
    first.serverClose(1006);
    await flush();

    const second = FakeWebSocket.instances[1]!;
    second.emitReady();
    expect(second.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 8, afterChangeSeq: 14},
    ]);
  });

  it('entrega los mensajes fuera de orden y descarta los repetidos por id', () => {
    const {socket} = setup();
    const handler = jest.fn();
    socket.subscribe('c1', handler, 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    ws.emit({
      type: 'message.created',
      message: serverMessage({id: 'm2', seq: 9}),
    });
    // Llega después del 9 pero es distinto: con fan-out puede pasar.
    ws.emit({
      type: 'message.created',
      message: serverMessage({id: 'm1', seq: 8}),
    });
    // Repetido del mismo mensaje: se descarta.
    ws.emit({
      type: 'message.created',
      message: serverMessage({id: 'm1', seq: 8}),
    });

    expect(handler).toHaveBeenCalledTimes(2);
    expect(handler).toHaveBeenLastCalledWith({
      type: 'created',
      message: expect.objectContaining({id: 'm1', seq: 8}),
    });
  });

  it('emite los eventos de borrado y de resync', () => {
    const {socket} = setup();
    const handler = jest.fn();
    socket.subscribe('c1', handler, 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    ws.emit({
      type: 'message.deleted',
      messageId: 'm1',
      channelId: 'c1',
      seq: 8,
    });
    ws.emit({
      type: 'resync_required',
      channelId: 'c1',
      reason: 'delta_too_large',
    });

    expect(handler).toHaveBeenCalledWith({
      type: 'deleted',
      messageId: 'm1',
      seq: 8,
    });
    expect(handler).toHaveBeenCalledWith({type: 'resync_required'});
  });

  it('emite la edición sin mover el seq de reconexión', async () => {
    const {socket} = setup();
    const handler = jest.fn();
    socket.subscribe('c1', handler, 7);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();
    const edited = serverMessage({
      seq: 3,
      content: 'corregido',
      editedAt: '2026-10-19T12:00:00.000Z',
    });

    first.emit({type: 'message.updated', message: edited});
    first.emit({type: 'message.updated', message: {id: 'roto'}});

    expect(handler).toHaveBeenCalledTimes(1);
    expect(handler).toHaveBeenCalledWith({type: 'updated', message: edited});

    first.serverClose(1006);
    await flush();
    const second = FakeWebSocket.instances[1]!;
    second.emitReady();
    expect(second.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 7},
    ]);
  });

  it('resuelve la edición cuando llega el ack', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.editMessage('m1', 'corregido');

    expect(ws.frames()).toContainEqual({
      type: 'message.edit',
      messageId: 'm1',
      content: 'corregido',
      nonce: 'nonce-1',
    });
    ws.emit({type: 'ack', nonce: 'nonce-1', messageId: 'm1', seq: 8});

    await expect(pending).resolves.toBeUndefined();
  });

  it('rechaza la edición con el código del protocolo', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.editMessage('m1', 'corregido');
    ws.emit({
      type: 'error',
      code: 'forbidden',
      detail: 'Solo el autor puede editar este mensaje',
      nonce: 'nonce-1',
    });

    await expect(pending).rejects.toMatchObject({
      message: 'Solo el autor puede editar este mensaje',
      code: 'forbidden',
    });
  });

  it('rechaza la edición si el servidor no la confirma a tiempo', async () => {
    jest.useFakeTimers();
    try {
      const {socket} = setup();
      socket.subscribe('c1', jest.fn(), 7);
      FakeWebSocket.instances[0]!.emitReady();

      const pending = socket.editMessage('m1', 'corregido');
      jest.advanceTimersByTime(1000);

      await expect(pending).rejects.toThrow(
        'El servidor no confirmó la edición',
      );
    } finally {
      jest.useRealTimers();
    }
  });

  it('reconecta y re-suscribe con el último seq visto', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();
    first.emit({type: 'message.created', message: serverMessage({seq: 8})});

    first.serverClose(1006);
    await flush();

    const second = FakeWebSocket.instances[1]!;
    second.emitReady();
    expect(second.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 8},
    ]);
  });

  it('reconecta con el seq más alto visto aunque llegue fuera de orden', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();
    first.emit({
      type: 'message.created',
      message: serverMessage({id: 'm2', seq: 9}),
    });
    first.emit({
      type: 'message.created',
      message: serverMessage({id: 'm1', seq: 8}),
    });

    first.serverClose(1006);
    await flush();

    const second = FakeWebSocket.instances[1]!;
    second.emitReady();
    expect(second.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 9},
    ]);
  });

  it('ante el cierre 4401 renueva la sesión y reconecta con el token nuevo', async () => {
    let token = 'token-1';
    const {socket, refreshSession} = setup({getAccessToken: () => token});
    refreshSession.mockImplementation(async () => {
      token = 'token-2';
    });
    socket.subscribe('c1', jest.fn(), 7);
    const first = FakeWebSocket.instances[0]!;
    first.emitReady();

    first.serverClose(4401);
    await flush();

    expect(refreshSession).toHaveBeenCalled();
    const second = FakeWebSocket.instances[1]!;
    expect(second.url).toBe(
      'wss://gateway.example/api/v1/ws?access_token=token-2',
    );
  });

  it('resuelve el envío cuando llega el ack', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.sendMessage('c1', 'hola');

    expect(ws.frames()).toContainEqual({
      type: 'message.send',
      channelId: 'c1',
      content: 'hola',
      nonce: 'nonce-1',
    });
    ws.emit({type: 'message.created', message: serverMessage()});
    ws.emit({type: 'ack', nonce: 'nonce-1', messageId: 'm1', seq: 8});

    await expect(pending).resolves.toMatchObject({
      id: 'm1',
      content: 'hola',
      seq: 8,
    });
  });

  it('resuelve la eliminación cuando llega el ack', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.deleteMessage('m1');

    expect(ws.frames()).toContainEqual({
      type: 'message.delete',
      messageId: 'm1',
      nonce: 'nonce-1',
    });
    ws.emit({type: 'ack', nonce: 'nonce-1', messageId: 'm1', seq: 8});

    await expect(pending).resolves.toBeUndefined();
  });

  it('rechaza la eliminación si el servidor responde error con el nonce', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.deleteMessage('m1');
    ws.emit({
      type: 'error',
      code: 'forbidden',
      detail: 'sin permiso',
      nonce: 'nonce-1',
    });

    // El código del protocolo viaja en el rechazo para mapearlo a un error de dominio.
    await expect(pending).rejects.toMatchObject({
      message: 'sin permiso',
      code: 'forbidden',
    });
  });

  it('rechaza la eliminación si la conexión no está lista', async () => {
    const {socket} = setup();

    await expect(socket.deleteMessage('m1')).rejects.toThrow('no está lista');
  });

  it('rechaza el envío si el servidor responde error con el nonce', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.sendMessage('c1', 'hola');
    ws.emit({
      type: 'error',
      code: 'forbidden',
      detail: 'sin permiso',
      nonce: 'nonce-1',
    });

    await expect(pending).rejects.toThrow('sin permiso');
  });

  it('no conecta sin access token', () => {
    const {socket} = setup({getAccessToken: () => null});

    socket.subscribe('c1', jest.fn(), 7);

    expect(FakeWebSocket.instances).toHaveLength(0);
  });

  it('close cancela la reconexión pendiente', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    socket.close();
    await flush();

    expect(FakeWebSocket.instances).toHaveLength(1);
  });

  describe('actividad de canales no suscritos', () => {
    it('conecta solo con escuchar actividad y la entrega a los oyentes', () => {
      const {socket} = setup();
      const onActivity = jest.fn();

      socket.onActivity(onActivity);
      const ws = FakeWebSocket.instances[0]!;
      ws.emitReady();
      ws.emit({
        type: 'channel.activity',
        channelId: 'c2',
        serverId: 's1',
        seq: 14,
      });

      expect(onActivity).toHaveBeenCalledWith({
        channelId: 'c2',
        serverId: 's1',
        seq: 14,
      });
    });

    it('descarta frames de actividad incompletos', () => {
      const {socket} = setup();
      const onActivity = jest.fn();
      socket.onActivity(onActivity);
      const ws = FakeWebSocket.instances[0]!;
      ws.emitReady();

      ws.emit({type: 'channel.activity', channelId: 'c2', seq: 14});
      ws.emit({type: 'channel.activity', channelId: 'c2', serverId: 's1'});

      expect(onActivity).not.toHaveBeenCalled();
    });

    it('deja de entregar al darse de baja', () => {
      const {socket} = setup();
      const onActivity = jest.fn();
      const stop = socket.onActivity(onActivity);
      const ws = FakeWebSocket.instances[0]!;
      ws.emitReady();

      stop();
      ws.emit({
        type: 'channel.activity',
        channelId: 'c2',
        serverId: 's1',
        seq: 14,
      });

      expect(onActivity).not.toHaveBeenCalled();
    });

    it('reconecta si solo hay oyentes de actividad', async () => {
      const {socket} = setup();
      socket.onActivity(jest.fn());
      FakeWebSocket.instances[0]!.serverClose(1006);

      await flush();

      expect(FakeWebSocket.instances).toHaveLength(2);
    });

    it('pide recargar los canales vigilados solo con la conexión lista', () => {
      const {socket} = setup();
      socket.onActivity(jest.fn());
      const ws = FakeWebSocket.instances[0]!;

      socket.refreshWatchedChannels();
      expect(ws.frames()).toEqual([]);

      ws.emitReady();
      socket.refreshWatchedChannels();
      expect(ws.frames()).toEqual([{type: 'watch.refresh'}]);
    });
  });
});

describe('MessagingSocket DMs', () => {
  it('envía dm.send y resuelve el ack con el conversationId', async () => {
    const {socket} = setup();
    socket.onDirectMessage(jest.fn());
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const pending = socket.sendDirectMessage('mateo', 'hola');

    expect(ws.frames()).toEqual([
      {
        type: 'dm.send',
        recipientUsername: 'mateo',
        content: 'hola',
        nonce: 'nonce-1',
      },
    ]);

    ws.emit({
      type: 'ack',
      nonce: 'nonce-1',
      messageId: 'm1',
      seq: 3,
      conversationId: 'dm-1',
    });

    await expect(pending).resolves.toMatchObject({
      id: 'm1',
      seq: 3,
      conversationId: 'dm-1',
    });
  });

  it('entrega a los oyentes los DMs de cualquier conversación', () => {
    const {socket} = setup();
    const onDirectMessage = jest.fn();
    socket.onDirectMessage(onDirectMessage);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const {channelId: _channelId, ...dmBase} = serverMessage({
      id: 'm2',
      seq: 4,
    });
    ws.emit({
      type: 'message.created',
      message: {...dmBase, conversationId: 'dm-1'},
    });

    expect(onDirectMessage).toHaveBeenCalledWith({
      type: 'created',
      message: expect.objectContaining({id: 'm2', conversationId: 'dm-1'}),
    });
  });

  it('entrega message.updated de DMs con conversationId', () => {
    const {socket} = setup();
    const onDirectMessage = jest.fn();
    socket.onDirectMessage(onDirectMessage);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const {channelId: _channelId, ...dmBase} = serverMessage({
      id: 'm2',
      seq: 4,
    });
    ws.emit({
      type: 'message.updated',
      message: {
        ...dmBase,
        conversationId: 'dm-1',
        content: 'editado',
        editedAt: '2026-10-09T12:01:00.000Z',
      },
    });

    expect(onDirectMessage).toHaveBeenCalledWith({
      type: 'updated',
      message: expect.objectContaining({
        id: 'm2',
        conversationId: 'dm-1',
        content: 'editado',
      }),
    });
  });

  it('entrega message.deleted de DMs con conversationId', () => {
    const {socket} = setup();
    const onDirectMessage = jest.fn();
    socket.onDirectMessage(onDirectMessage);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    ws.emit({
      type: 'message.deleted',
      messageId: 'm2',
      conversationId: 'dm-1',
      seq: 4,
    });

    expect(onDirectMessage).toHaveBeenCalledWith({
      type: 'deleted',
      messageId: 'm2',
      conversationId: 'dm-1',
      seq: 4,
    });
  });

  it('envía dm.edit y resuelve cuando llega el ack', async () => {
    const {socket} = setup();
    socket.onDirectMessage(jest.fn());
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const pending = socket.editDirectMessage('m1', 'editado');

    expect(ws.frames()).toEqual([
      {
        type: 'dm.edit',
        messageId: 'm1',
        content: 'editado',
        nonce: 'nonce-1',
      },
    ]);

    ws.emit({
      type: 'ack',
      nonce: 'nonce-1',
      messageId: 'm1',
      seq: 8,
      conversationId: 'dm-1',
    });

    await expect(pending).resolves.toBeUndefined();
  });

  it('envía dm.delete y resuelve cuando llega el ack', async () => {
    const {socket} = setup();
    socket.onDirectMessage(jest.fn());
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const pending = socket.deleteDirectMessage('m1');

    expect(ws.frames()).toEqual([
      {type: 'dm.delete', messageId: 'm1', nonce: 'nonce-1'},
    ]);

    ws.emit({
      type: 'ack',
      nonce: 'nonce-1',
      messageId: 'm1',
      seq: 8,
      conversationId: 'dm-1',
    });

    await expect(pending).resolves.toBeUndefined();
  });

  it('rechaza el envío cuando el servidor responde blocked', async () => {
    const {socket} = setup();
    socket.onDirectMessage(jest.fn());
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const pending = socket.sendDirectMessage('mateo', 'hola');

    ws.emit({
      type: 'error',
      code: 'blocked',
      detail: 'No podés enviar mensajes a este usuario',
      nonce: 'nonce-1',
    });

    await expect(pending).rejects.toThrow(
      'No podés enviar mensajes a este usuario',
    );
  });

  it('avisa la reconexión recién después de una caída', async () => {
    const {socket} = setup();
    const onReconnect = jest.fn();
    socket.onReconnect(onReconnect);
    socket.onDirectMessage(jest.fn());

    FakeWebSocket.instances[0]!.emitReady();
    expect(onReconnect).not.toHaveBeenCalled();

    FakeWebSocket.instances[0]!.serverClose(1006);
    await flush();
    FakeWebSocket.instances[1]!.emitReady();

    expect(onReconnect).toHaveBeenCalledTimes(1);
  });

  it('reconecta si solo hay oyentes de DMs', async () => {
    const {socket} = setup();
    socket.onDirectMessage(jest.fn());
    FakeWebSocket.instances[0]!.serverClose(1006);

    await flush();

    expect(FakeWebSocket.instances).toHaveLength(2);
  });
});

describe('oyentes de canal en un socket de sesión', () => {
  it('comparte subscribe y solo desuscribe al retirar el último oyente', () => {
    const {socket} = setup();
    const a = jest.fn(),
      b = jest.fn();
    const stopA = socket.subscribe('c1', a, 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const stopB = socket.subscribe('c1', b, 8);
    expect(ws.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 7},
    ]);
    ws.emit({type: 'message.created', message: serverMessage()});
    expect(a).toHaveBeenCalledTimes(1);
    expect(b).toHaveBeenCalledTimes(1);
    stopA();
    stopA();
    expect(
      ws.frames().filter(frame => frame.type === 'unsubscribe'),
    ).toHaveLength(0);
    ws.emit({
      type: 'message.updated',
      message: serverMessage({content: 'editado'}),
    });
    expect(a).toHaveBeenCalledTimes(1);
    expect(b).toHaveBeenCalledTimes(2);
    stopB();
    stopB();
    expect(
      ws.frames().filter(frame => frame.type === 'unsubscribe'),
    ).toHaveLength(1);
    socket.close();
  });

  it('mantiene el cursor mayor y un cleanup antiguo no retira un registro nuevo', async () => {
    const {socket} = setup();
    const stopA = socket.subscribe('c1', jest.fn(), 7);
    socket.subscribe('c1', jest.fn(), 12);
    const old = FakeWebSocket.instances[0]!;
    old.emitReady();
    stopA();
    old.serverClose(1006);
    await flush();
    const current = FakeWebSocket.instances[1]!;
    current.emitReady();
    expect(current.frames()).toEqual([
      {type: 'subscribe', channelId: 'c1', afterSeq: 12},
    ]);
    socket.close();
  });

  it('admite el mismo callback dos veces y aísla errores entre oyentes', () => {
    const {socket} = setup();
    const handler = jest.fn(),
      other = jest.fn();
    const stop = socket.subscribe('c1', handler);
    socket.subscribe('c1', handler);
    socket.subscribe('c1', () => {
      throw new Error('consumer failure');
    });
    socket.subscribe('c1', other);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    stop();
    expect(() =>
      ws.emit({
        type: 'message.deleted',
        channelId: 'c1',
        messageId: 'm1',
        seq: 8,
      }),
    ).not.toThrow();
    expect(handler).toHaveBeenCalledTimes(1);
    expect(other).toHaveBeenCalledTimes(1);
    socket.close();
  });

  it('el cleanup de una suscripción retirada no afecta la nueva del mismo canal', () => {
    const {socket} = setup();
    const oldStop = socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    oldStop();
    const handler = jest.fn();
    socket.subscribe('c1', handler, 9);
    oldStop();
    ws.emit({type: 'resync_required', channelId: 'c1'});
    expect(handler).toHaveBeenCalledWith({type: 'resync_required'});
    expect(
      ws.frames().filter(frame => frame.type === 'unsubscribe'),
    ).toHaveLength(1);
    socket.close();
  });
});

describe('MessagingSocket menciones', () => {
  it('entrega mention.created aunque no haya un canal abierto', () => {
    const {socket} = setup();
    const handler = jest.fn();
    socket.onMention(handler);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const message = serverMessage({
      id: 'm-mention',
      mentions: [{kind: 'user', target: 'lucia'}],
    });
    ws.emit({
      type: 'mention.created',
      channelId: 'c1',
      serverId: 's1',
      message,
    });

    expect(handler).toHaveBeenCalledWith({
      channelId: 'c1',
      serverId: 's1',
      message: expect.objectContaining({
        id: 'm-mention',
        mentions: [{kind: 'user', target: 'lucia'}],
      }),
    });
  });

  it('descarta mention.created sin servidor o sin mensaje', () => {
    const {socket} = setup();
    const handler = jest.fn();
    socket.onMention(handler);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    ws.emit({type: 'mention.created', channelId: 'c1', message: {}});
    ws.emit({
      type: 'mention.created',
      channelId: 'c1',
      message: serverMessage(),
    });

    expect(handler).not.toHaveBeenCalled();
  });
});

describe('MessagingSocket menciones y mensajes', () => {
  it('no suprime el message.created del canal abierto por haber recibido la mención', () => {
    const {socket} = setup();
    const channelHandler = jest.fn();
    socket.subscribe('c1', channelHandler, 0);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    const message = serverMessage({
      id: 'm-mention',
      seq: 9,
      mentions: [{kind: 'user', target: 'lucia', self: true}],
    });

    ws.emit({
      type: 'mention.created',
      channelId: 'c1',
      serverId: 's1',
      message,
    });
    ws.emit({type: 'message.created', message});

    expect(channelHandler).toHaveBeenCalledWith({
      type: 'created',
      message: expect.objectContaining({id: 'm-mention'}),
    });
  });
});

describe('MessagingSocket ack con menciones', () => {
  it('resuelve el envío con las menciones que trae el ack', async () => {
    const {socket} = setup();
    socket.subscribe('c1', jest.fn(), 7);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();

    const pending = socket.sendMessage('c1', 'hola @mateo');
    ws.emit({
      type: 'ack',
      nonce: 'nonce-1',
      messageId: 'm1',
      seq: 8,
      mentions: [{kind: 'user', target: 'mateo'}],
    });

    await expect(pending).resolves.toMatchObject({
      id: 'm1',
      content: 'hola @mateo',
      mentions: [{kind: 'user', target: 'mateo'}],
    });
  });
});

describe('adjuntos de mensajes', () => {
  const attempt = {
    requestId: '33333333-3333-4333-8333-333333333333',
    nonce: '44444444-4444-4444-8444-444444444444',
    filename: 'informe.pdf',
  };
  const attachment = {
    uploadId: '55555555-5555-4555-8555-555555555555',
    filename: attempt.filename,
    status: 'pending',
  };
  const prepared = () => ({
    type: 'attachment.prepared',
    requestId: attempt.requestId,
    uploadId: attachment.uploadId,
    method: 'PUT',
    url: 'https://storage.googleapis.com/fixture/informe?signature=synthetic',
    headers: {'x-goog-if-generation-match': '0'},
    expiresAt: new Date(Date.now() + 60_000).toISOString(),
  });

  function connect() {
    const {socket} = setup();
    const listener = jest.fn();
    socket.subscribe('ch-1', listener);
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    return {socket, listener, ws};
  }

  it.each([
    [
      {channelId: 'ch-1'},
      {type: 'message.send', channelId: 'ch-1'},
      'texto y archivo',
    ],
    [
      {recipientUsername: 'ana'},
      {type: 'dm.send', recipientUsername: 'ana'},
      '',
    ],
  ] as const)(
    'prepara y vincula con el destino %o',
    async (target, frame, content) => {
      const {socket, ws} = connect();
      const pending = socket.sendAttachment(target, content, attempt);
      expect(ws.frames().at(-1)).toEqual({
        type: 'attachment.prepare',
        ...target,
        requestId: attempt.requestId,
        filename: attempt.filename,
      });
      const grant = prepared();
      ws.emit({...grant, requestId: 'de-otro-intento'});
      await Promise.resolve();
      expect(ws.frames().at(-1)?.type).toBe('attachment.prepare');

      ws.emit(grant);
      await Promise.resolve();
      expect(ws.frames().at(-1)).toEqual({
        ...frame,
        content,
        nonce: attempt.nonce,
        attachmentUploadId: attachment.uploadId,
      });
      ws.emit({
        type: 'ack',
        nonce: attempt.nonce,
        attachment,
        messageId: 'm1',
        seq: 1,
        ...('recipientUsername' in target ? {conversationId: 'cv1'} : {}),
      });
      const result = await pending;
      expect(result.message).toMatchObject({id: 'm1', content, attachment});
      expect(result.message).not.toHaveProperty('url');
      expect(result.reservation).toMatchObject({
        uploadId: attachment.uploadId,
        url: grant.url,
      });
      socket.close();
    },
  );

  it('correlaciona el error de preparación y evita duplicar un intento en vuelo', async () => {
    const {socket, ws} = connect();
    const pending = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    await expect(
      socket.sendAttachment({channelId: 'ch-1'}, '', attempt),
    ).rejects.toMatchObject({code: 'attachment_in_progress'});
    const rejection = expect(pending).rejects.toMatchObject({
      code: 'forbidden',
    });
    ws.emit({type: 'error', requestId: 'otro', code: 'forbidden'});
    ws.emit({type: 'error', requestId: attempt.requestId, code: 'forbidden'});
    await rejection;
    expect(
      ws.frames().filter(frame => frame.type === 'attachment.prepare'),
    ).toHaveLength(1);
    expect(ws.frames().some(frame => frame.type === 'message.send')).toBe(
      false,
    );
    socket.close();
  });

  it.each([
    [
      'url insegura',
      () => ({url: 'http://storage.googleapis.com/fixture'}),
      'invalid_attachment_reservation',
    ],
    [
      'método inesperado',
      () => ({method: 'POST'}),
      'invalid_attachment_reservation',
    ],
    [
      'cabecera inválida',
      () => ({headers: {bad: 'one\r\ntwo'}}),
      'invalid_attachment_reservation',
    ],
    [
      'reserva vencida',
      () => ({expiresAt: '2000-01-01T00:00:00Z'}),
      'attachment_reservation_expired',
    ],
  ] as const)('rechaza %s antes de vincular', async (_, changes, code) => {
    const {socket, ws} = connect();
    const pending = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    const rejection = expect(pending).rejects.toMatchObject({code});
    ws.emit({...prepared(), ...changes()});
    await rejection;
    expect(ws.frames().some(frame => frame.type === 'message.send')).toBe(
      false,
    );
    socket.close();
  });

  it('rechaza un texto vacío sin archivo y las preparaciones que agotan la espera', async () => {
    jest.useFakeTimers();
    const {socket, ws} = connect();
    try {
      await expect(socket.sendMessage('ch-1', ' ')).rejects.toMatchObject({
        code: 'invalid_payload',
      });
      const pending = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
      const rejection = expect(pending).rejects.toMatchObject({
        code: 'attachment_timeout',
      });
      await jest.advanceTimersByTimeAsync(1000);
      await rejection;
      ws.emit(prepared());
      expect(ws.frames().some(frame => frame.type === 'message.send')).toBe(
        false,
      );
    } finally {
      socket.close();
      jest.useRealTimers();
    }
  });

  it('cancela al desconectar y permite recuperar con los mismos identificadores', async () => {
    const {socket, ws} = connect();
    const original = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    ws.emit(prepared());
    await Promise.resolve();
    const rejection = expect(original).rejects.toThrow('La conexión se cerró');
    ws.serverClose(1006);
    await rejection;
    await flush();

    const reconnected = FakeWebSocket.instances.at(-1)!;
    reconnected.emitReady();
    const retry = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    expect(reconnected.frames().at(-1)).toMatchObject({
      requestId: attempt.requestId,
    });
    reconnected.emit(prepared());
    await Promise.resolve();
    expect(reconnected.frames().at(-1)).toMatchObject({nonce: attempt.nonce});
    reconnected.emit({
      type: 'ack',
      nonce: attempt.nonce,
      messageId: 'm1',
      seq: 1,
      attachment,
    });
    await expect(retry).resolves.toMatchObject({message: {attachment}});
    socket.close();
  });

  it('conserva la confirmación del evento y exige que el ACK corresponda a la reserva', async () => {
    const {socket, listener, ws} = connect();
    const pending = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    ws.emit(prepared());
    await Promise.resolve();
    const confirmed = {...attachment, status: 'confirmed'};
    ws.emit({
      type: 'message.created',
      message: serverMessage({
        channelId: 'ch-1',
        content: '',
        attachment: {...attachment, status: 'confirmed'},
      }),
    });
    expect(listener).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'created',
        message: expect.objectContaining({attachment: confirmed}),
      }),
    );
    ws.emit({
      type: 'ack',
      nonce: attempt.nonce,
      attachment,
      messageId: 'm1',
      seq: 1,
    });
    await expect(pending).resolves.toMatchObject({
      message: {attachment: confirmed},
    });

    const invalid = socket.sendAttachment({channelId: 'ch-1'}, '', attempt);
    ws.emit(prepared());
    await Promise.resolve();
    const rejection = expect(invalid).rejects.toMatchObject({
      code: 'invalid_attachment_ack',
    });
    ws.emit({type: 'ack', nonce: attempt.nonce, messageId: 'm1', seq: 1});
    await rejection;
    socket.close();
  });
});

it('verifica el adjunto del mensaje con un requestId propio e ignora otros frames', async () => {
  const {socket} = setup();
  socket.subscribe('ch-1', jest.fn());
  const ws = FakeWebSocket.instances[0]!;
  ws.emitReady();

  const checked = socket.checkAttachment('u-1', 'm-1');
  expect(ws.frames().at(-1)).toEqual({
    type: 'attachment.check',
    requestId: 'nonce-1',
    uploadId: 'u-1',
    messageId: 'm-1',
  });
  ws.emit({
    type: 'attachment.status',
    requestId: 'otro',
    uploadId: 'u-1',
    status: 'closed',
  });
  ws.emit({type: 'attachment.prepared', requestId: 'nonce-1'});
  ws.emit({
    type: 'attachment.status',
    requestId: 'nonce-1',
    uploadId: 'u-1',
    status: 'confirmed',
  });
  await expect(checked).resolves.toBe('confirmed');

  const next = socket.checkAttachment('u-1', 'm-1');
  const rejection = expect(next).rejects.toMatchObject({
    code: 'invalid_attachment_status',
  });
  ws.emit({
    type: 'attachment.status',
    requestId: 'nonce-1',
    uploadId: 'u-2',
    status: 'confirmed',
  });
  await rejection;
  socket.close();
});

describe('MessagingSocket · estado de actividad', () => {
  function ready() {
    const {socket} = setup({createNonce: () => 'presence-1'});
    socket.subscribe('ch-1', jest.fn());
    const ws = FakeWebSocket.instances[0]!;
    ws.emitReady();
    return {socket, ws};
  }

  it('consulta los estados y descarta los que no conoce', async () => {
    const {socket, ws} = ready();

    const statuses = socket.queryPresence(['ana', 'bruno']);
    expect(ws.frames().at(-1)).toEqual({
      type: 'presence.query',
      requestId: 'presence-1',
      usernames: ['ana', 'bruno'],
    });
    ws.emit({
      type: 'presence.statuses',
      requestId: 'presence-1',
      statuses: {ana: 'idle', bruno: 'away'},
    });

    await expect(statuses).resolves.toEqual({ana: 'idle'});
  });

  it('rechaza con el error de messaging y si no está conectado', async () => {
    const {socket, ws} = ready();
    const statuses = socket.queryPresence(['ana']);
    ws.emit({
      type: 'error',
      requestId: 'presence-1',
      code: 'presence_unavailable',
      detail: 'No disponible',
    });
    await expect(statuses).rejects.toMatchObject({
      code: 'presence_unavailable',
    });

    const {socket: notReady} = setup();
    await expect(notReady.queryPresence(['ana'])).rejects.toThrow(
      'no está lista',
    );
  });
});
