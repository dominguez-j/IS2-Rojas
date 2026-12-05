import {Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';

import {HttpReadStateRepository} from '../data/HttpReadStateRepository';
import type {
  ChannelActivityEvent,
  ChannelMentionEvent,
  MessagingSocket,
} from '../data/MessagingSocket';

function setup() {
  const request = jest.fn();
  const client = {request} as unknown as ApiClient;
  let activityHandler: ((event: ChannelActivityEvent) => void) | null = null;
  let mentionHandler: ((event: ChannelMentionEvent) => void) | null = null;
  const unsubscribe = jest.fn();
  const socket = {
    onActivity: jest.fn((handler: (event: ChannelActivityEvent) => void) => {
      activityHandler = handler;
      return unsubscribe;
    }),
    onMention: jest.fn((handler: (event: ChannelMentionEvent) => void) => {
      mentionHandler = handler;
      return unsubscribe;
    }),
    refreshWatchedChannels: jest.fn(),
  } as unknown as MessagingSocket;
  const repository = new HttpReadStateRepository(client, socket);
  return {
    repository,
    request,
    socket,
    unsubscribe,
    emitActivity: (event: ChannelActivityEvent) => activityHandler?.(event),
    emitMention: (event: ChannelMentionEvent) => mentionHandler?.(event),
  };
}

describe('HttpReadStateRepository', () => {
  it('lista el estado de lectura de los canales que el usuario ve', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue({
      items: [
        {
          channelId: 'c1',
          serverId: 's1',
          lastSeq: 9,
          lastReadSeq: 4,
          hasUnread: true,
          hasMention: true,
        },
        {
          channelId: 'c2',
          serverId: 's1',
          lastSeq: 0,
          lastReadSeq: 0,
          hasUnread: false,
        },
      ],
    });

    await expect(repository.listReadStates()).resolves.toEqual([
      {
        channelId: 'c1',
        serverId: 's1',
        hasUnread: true,
        hasMention: true,
        mentionCount: 1,
      },
      {
        channelId: 'c2',
        serverId: 's1',
        hasUnread: false,
        hasMention: false,
        mentionCount: 0,
      },
    ]);
    expect(request).toHaveBeenCalledWith(Endpoints.messaging.readStates, {
      auth: true,
    });
  });

  it('marca el canal leído hasta el último mensaje que tenga', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue(undefined);

    await repository.markChannelRead('c 1');

    expect(request).toHaveBeenCalledWith('/api/v1/channels/c%201/read-state', {
      method: 'PUT',
      auth: true,
      body: {lastReadSeq: Number.MAX_SAFE_INTEGER},
    });
  });

  it('marca leídos todos los canales del servidor', async () => {
    const {repository, request} = setup();
    request.mockResolvedValue(undefined);

    await repository.markServerRead('s 1');

    expect(request).toHaveBeenCalledWith(
      '/api/v1/channels/read-states?serverId=s%201',
      {
        method: 'PUT',
        auth: true,
      },
    );
  });

  it('propaga el error al marcar leído', async () => {
    const {repository, request} = setup();
    request.mockRejectedValue(new Error('sin red'));

    await expect(repository.markChannelRead('c1')).rejects.toThrow('sin red');
  });

  it('traduce las menciones del socket al canal y servidor', () => {
    const {repository, emitMention, unsubscribe} = setup();
    const onMention = jest.fn();

    const stop = repository.subscribeToMentions(onMention);
    emitMention({
      channelId: 'c1',
      serverId: 's1',
      message: {
        id: 'm1',
        seq: 3,
        channelId: 'c1',
        author: 'mateo',
        content: 'hola @lucia',
        createdAt: '2026-11-12T12:00:00.000Z',
        editedAt: null,
      },
    });
    stop();

    expect(onMention).toHaveBeenCalledWith({
      channelId: 'c1',
      serverId: 's1',
      messageId: 'm1',
    });
    expect(unsubscribe).toHaveBeenCalled();
  });

  it('traduce la actividad del socket sin exponer el seq', () => {
    const {repository, emitActivity, unsubscribe} = setup();
    const onActivity = jest.fn();

    const stop = repository.subscribeToActivity(onActivity);
    emitActivity({channelId: 'c1', serverId: 's1', seq: 12});
    stop();

    expect(onActivity).toHaveBeenCalledWith({channelId: 'c1', serverId: 's1'});
    expect(unsubscribe).toHaveBeenCalled();
  });

  it('delega la recarga de canales vigilados en el socket', () => {
    const {repository, socket} = setup();

    repository.refreshWatchedChannels();

    expect(socket.refreshWatchedChannels).toHaveBeenCalled();
  });
});
