import {Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';

import {HttpDirectMessageRepository} from '../data/HttpDirectMessageRepository';
import {
  MessagingSocketError,
  type DirectMessageEvent,
  type MessagingSocket,
  type ServerMessage,
} from '../../server/data/MessagingSocket';
import {
  DirectMessageBlockedError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../../server/model/ServerErrors';

const profile = {
  profileId: 'p1',
  username: 'mateo',
  alias: 'Mateo',
  description: '',
  state: 'ONLINE',
  statusText: null,
  metadata: {
    createdAt: '2024-01-01T00:00:00.000Z',
    updatedAt: '2024-01-01T00:00:00.000Z',
    deletedAt: null,
  },
};

function dmMessage(overrides: Partial<ServerMessage> = {}): ServerMessage {
  return {
    id: 'm1',
    seq: 3,
    conversationId: 'dm-1',
    author: 'mateo',
    content: 'hola',
    createdAt: '2026-10-20T12:00:00.000Z',
    editedAt: null,
    ...overrides,
  };
}

function setup() {
  const request = jest.fn().mockImplementation((path: string) => {
    if (path === Endpoints.users.profile('mateo'))
      return Promise.resolve(profile);
    return Promise.resolve({});
  });
  const client = {request} as unknown as ApiClient;
  const socket = {
    sendDirectMessage: jest.fn(),
    editDirectMessage: jest.fn(),
    deleteDirectMessage: jest.fn(),
    onDirectMessage: jest.fn().mockReturnValue(jest.fn()),
    onReconnect: jest.fn().mockReturnValue(jest.fn()),
  } as unknown as MessagingSocket;
  return {
    repository: new HttpDirectMessageRepository(client, socket, 'lucia'),
    request,
    socket,
  };
}

describe('HttpDirectMessageRepository', () => {
  it('lista conversaciones y resuelve el perfil del participante', async () => {
    const {repository, request} = setup();
    request.mockImplementation((path: string) => {
      if (path === Endpoints.messaging.conversations) {
        return Promise.resolve({
          items: [
            {
              id: 'dm-1',
              participantUsername: 'mateo',
              lastMessage: dmMessage(),
              lastSeq: 3,
              lastReadSeq: 1,
              hasUnread: true,
              unreadCount: 2,
            },
          ],
        });
      }
      return Promise.resolve(profile);
    });

    const conversations = await repository.listDirectMessages();

    expect(conversations[0]).toMatchObject({
      id: 'dm-1',
      username: 'mateo',
      name: 'Mateo',
      lastMessagePreview: 'hola',
      unreadCount: 2,
      hasUnread: true,
    });
  });

  it('mapea el historial y marca los mensajes propios', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [dmMessage({author: 'lucia'})],
      nextBefore: 1,
      nextAfter: 3,
    });

    const page = await repository.listDirectMessageHistory('dm-1');

    expect(request).toHaveBeenCalledWith(
      Endpoints.messaging.conversationMessages('dm-1'),
      {auth: true},
    );
    expect(page.items[0]).toMatchObject({
      id: 'm1',
      isCurrentUser: true,
      conversationId: 'dm-1',
    });
    expect(page.nextAfter).toBe(3);
  });

  it('busca mensajes dentro de la conversación', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [dmMessage({content: 'hola mundo'})],
      total: 1,
    });

    const page = await repository.searchDirectMessages(
      'dm-1',
      'hola',
      undefined,
      20,
      0,
    );

    expect(request).toHaveBeenCalledWith(
      `${Endpoints.messaging.conversationSearch('dm-1')}?q=hola&limit=20&offset=0`,
      {auth: true},
    );
    expect(page.total).toBe(1);
    expect(page.items[0]).toMatchObject({
      id: 'm1',
      conversationId: 'dm-1',
      text: 'hola mundo',
    });
  });

  it('carga una página alrededor de un mensaje para abrir un resultado', async () => {
    const {repository, request} = setup();
    request.mockImplementation((path: string) => {
      if (path.includes('before=4')) {
        return Promise.resolve({
          items: [dmMessage({id: 'm1', seq: 1}), dmMessage({id: 'm2', seq: 2})],
          nextBefore: 1,
          nextAfter: 2,
        });
      }
      return Promise.resolve({
        items: [dmMessage({id: 'm4', seq: 4})],
        nextBefore: 4,
        nextAfter: 4,
      });
    });

    const page = await repository.listDirectMessageHistoryAround('dm-1', 3);

    expect(page.items.map(message => message.id)).toEqual(['m1', 'm2', 'm4']);
    expect(page.nextBefore).toBe(1);
    expect(page.nextAfter).toBe(4);
  });

  it('envía por el socket y marca la conversación como leída', async () => {
    const {repository, request, socket} = setup();
    (socket.sendDirectMessage as jest.Mock).mockResolvedValue(dmMessage());
    request.mockResolvedValue(undefined);

    const message = await repository.sendDirectMessage('mateo', 'hola');
    await repository.markDirectMessageRead('dm-1', 3);

    expect(socket.sendDirectMessage).toHaveBeenCalledWith('mateo', 'hola');
    expect(message.conversationId).toBe('dm-1');
    expect(request).toHaveBeenCalledWith(
      Endpoints.messaging.conversationReadState('dm-1'),
      {method: 'PUT', body: {lastReadSeq: 3}, auth: true},
    );
  });

  it('traduce el bloqueo del socket a un error de dominio', async () => {
    const {repository, socket} = setup();
    (socket.sendDirectMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('blocked', 'blocked'),
    );

    await expect(
      repository.sendDirectMessage('mateo', 'hola'),
    ).rejects.toBeInstanceOf(DirectMessageBlockedError);
  });

  it('no envía un mensaje directo a uno mismo', async () => {
    const {repository, socket} = setup();

    await expect(repository.sendDirectMessage('Lucia', 'hola')).rejects.toThrow(
      'No podés enviarte un mensaje directo a vos mismo',
    );
    expect(socket.sendDirectMessage).not.toHaveBeenCalled();
  });

  it('filtra los eventos en vivo por conversación', () => {
    const {repository, socket} = setup();
    const onEvent = jest.fn();
    let listener: ((event: DirectMessageEvent) => void) | undefined;
    (socket.onDirectMessage as jest.Mock).mockImplementation(handler => {
      listener = handler;
      return jest.fn();
    });

    repository.subscribeToDirectMessages('dm-1', onEvent);
    listener?.({type: 'created', message: dmMessage()});
    listener?.({
      type: 'created',
      message: dmMessage({id: 'm2', conversationId: 'dm-2'}),
    });
    listener?.({
      type: 'updated',
      message: dmMessage({content: 'editado'}),
    });
    listener?.({
      type: 'deleted',
      messageId: 'm1',
      conversationId: 'dm-1',
      seq: 3,
    });
    listener?.({
      type: 'deleted',
      messageId: 'm2',
      conversationId: 'dm-2',
      seq: 3,
    });

    expect(onEvent).toHaveBeenCalledTimes(3);
    expect(onEvent.mock.calls[0][0]).toMatchObject({
      type: 'created',
      message: {id: 'm1'},
    });
    expect(onEvent.mock.calls[1][0]).toMatchObject({
      type: 'updated',
      message: {id: 'm1', text: 'editado'},
    });
    expect(onEvent.mock.calls[2][0]).toEqual({
      type: 'deleted',
      messageId: 'm1',
    });
  });

  it('edita y elimina mensajes directos por el socket', async () => {
    const {repository, socket} = setup();
    (socket.editDirectMessage as jest.Mock).mockResolvedValue(undefined);
    (socket.deleteDirectMessage as jest.Mock).mockResolvedValue(undefined);

    await repository.editDirectMessage('m1', 'editado');
    await repository.deleteDirectMessage('m1');

    expect(socket.editDirectMessage).toHaveBeenCalledWith('m1', 'editado');
    expect(socket.deleteDirectMessage).toHaveBeenCalledWith('m1');
  });

  it('traduce el rechazo de edición y borrado a errores de dominio', async () => {
    const {repository, socket} = setup();
    (socket.editDirectMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('forbidden', 'forbidden'),
    );
    (socket.deleteDirectMessage as jest.Mock).mockRejectedValue(
      new MessagingSocketError('forbidden', 'forbidden'),
    );

    await expect(
      repository.editDirectMessage('m1', 'x'),
    ).rejects.toBeInstanceOf(MessageEditForbiddenError);
    await expect(repository.deleteDirectMessage('m1')).rejects.toBeInstanceOf(
      MessageDeleteForbiddenError,
    );
  });

  it('avisa cualquier evento de DM para refrescar el listado', () => {
    const {repository, socket} = setup();
    const onMessage = jest.fn();
    let listener: ((event: DirectMessageEvent) => void) | undefined;
    (socket.onDirectMessage as jest.Mock).mockImplementation(handler => {
      listener = handler;
      return jest.fn();
    });

    repository.subscribeToAllDirectMessages(onMessage);
    listener?.({type: 'updated', message: dmMessage()});
    listener?.({
      type: 'deleted',
      messageId: 'm1',
      conversationId: 'dm-1',
      seq: 3,
    });

    expect(onMessage).toHaveBeenCalledTimes(2);
    expect(onMessage).toHaveBeenCalledWith('dm-1');
  });

  it('avisa solo los DMs nuevos de otras personas para el sonido', () => {
    const {repository, socket} = setup();
    const onMessage = jest.fn();
    let listener: ((event: DirectMessageEvent) => void) | undefined;
    (socket.onDirectMessage as jest.Mock).mockImplementation(handler => {
      listener = handler;
      return jest.fn();
    });

    repository.subscribeToIncomingDirectMessages(onMessage);
    listener?.({type: 'created', message: dmMessage({author: 'Lucia'})});
    listener?.({type: 'updated', message: dmMessage()});
    listener?.({
      type: 'deleted',
      messageId: 'm1',
      conversationId: 'dm-1',
      seq: 3,
    });
    expect(onMessage).not.toHaveBeenCalled();

    listener?.({type: 'created', message: dmMessage({author: 'mateo'})});
    expect(onMessage).toHaveBeenCalledTimes(1);
    expect(onMessage).toHaveBeenCalledWith('dm-1');
  });

  it('delega el aviso de reconexión al socket', () => {
    const {repository, socket} = setup();
    const onReconnect = jest.fn();

    repository.subscribeToReconnect(onReconnect);

    expect(socket.onReconnect).toHaveBeenCalledWith(onReconnect);
  });
});

it('conserva el adjunto confirmado del historial HTTP de un DM', async () => {
  const {repository, request} = setup();
  const attachment = {
    uploadId: '55555555-5555-4555-8555-555555555555',
    status: 'confirmed' as const,
  };
  request.mockResolvedValue({
    items: [dmMessage({content: '', attachment})],
    nextBefore: null,
    nextAfter: 3,
  });
  await expect(
    repository.listDirectMessageHistory('dm-1'),
  ).resolves.toMatchObject({
    items: [{text: '', attachment}],
  });
});
