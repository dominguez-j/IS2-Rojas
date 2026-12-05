import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {
  ChannelMessageEvent,
  ChatMessage,
  DirectMessageConversation,
  MessageAuthor,
} from '../../features/server/model/ServerModel';
import type {DirectMessageRepository} from '../../features/home/model/DirectMessageRepository';
import {
  DIRECT_MESSAGE_READ_DEBOUNCE_MS,
  useDirectMessages,
} from '../hooks/useDirectMessages';

const conversation: DirectMessageConversation = {
  id: 'dm-1',
  name: 'Mateo',
  initials: 'M',
  color: '#8B5CF6',
  state: 'online',
  username: 'mateo',
};

const messageAuthor: MessageAuthor = {
  authorId: 'lucia',
  authorName: 'Lucía',
  authorInitials: 'LU',
  authorColor: '#2DD4A8',
  authorPhoto: null,
};

function message(id: string, seq: number, text = id): ChatMessage {
  return {
    id,
    authorId: 'mateo',
    authorName: 'Mateo',
    authorInitials: 'M',
    authorColor: '#8B5CF6',
    isCurrentUser: false,
    text,
    time: '12:00',
    seq,
  };
}

function ownMessage(id: string, seq: number, text: string): ChatMessage {
  return {
    id,
    authorId: 'lucia',
    authorName: 'Lucía',
    authorInitials: 'LU',
    authorColor: '#2DD4A8',
    authorPhoto: null,
    isCurrentUser: true,
    text,
    time: '12:00',
    seq,
    conversationId: 'dm-1',
  };
}

function page(
  items: ChatMessage[],
  nextBefore: number | null,
  nextAfter: number | null,
) {
  return {items, nextBefore, nextAfter};
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return {promise, resolve, reject};
}

function buildRepository(
  overrides: Partial<DirectMessageRepository> = {},
): DirectMessageRepository {
  return {
    listDirectMessages: jest.fn().mockResolvedValue([]),
    listDirectMessageHistory: jest.fn().mockResolvedValue(page([], null, null)),
    listDirectMessageHistoryAround: jest
      .fn()
      .mockResolvedValue(page([], null, null)),
    searchDirectMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendDirectMessage: jest.fn(),
    editDirectMessage: jest.fn(),
    deleteDirectMessage: jest.fn(),
    subscribeToDirectMessages: jest.fn().mockReturnValue(() => {}),
    subscribeToAllDirectMessages: jest.fn().mockReturnValue(() => {}),
    subscribeToIncomingDirectMessages: jest.fn().mockReturnValue(() => {}),
    subscribeToReconnect: jest.fn().mockReturnValue(() => {}),
    markDirectMessageRead: jest.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

describe('useDirectMessages', () => {
  it('abre y resalta un mensaje buscado con su contexto', async () => {
    const around = jest
      .fn()
      .mockResolvedValue(
        page([message('m1', 1), message('m2', 2), message('m3', 3)], 1, 3),
      );
    const repository = buildRepository({
      listDirectMessageHistoryAround: around,
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.focusMessage('dm-1', 'm2', 2);
    });

    await waitFor(() => expect(result.current.highlightedMessageId).toBe('m2'));
    expect(around).toHaveBeenCalledWith('dm-1', 2);
    expect(result.current.directMessageMessages['dm-1']).toHaveLength(3);
    expect(result.current.hasOlderMessages).toBe(true);
  });

  it('avisa que está yendo al mensaje directo buscado hasta que carga', async () => {
    let resolveAround: (value: unknown) => void = () => undefined;
    const around = jest.fn().mockReturnValue(
      new Promise(resolve => {
        resolveAround = resolve;
      }),
    );
    const repository = buildRepository({
      listDirectMessageHistoryAround: around,
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.focusMessage('dm-1', 'm2', 2);
    });
    expect(result.current.focusingMessage).toBe(true);

    await act(async () => {
      resolveAround(page([message('m1', 1), message('m2', 2)], null, null));
    });

    await waitFor(() => expect(result.current.highlightedMessageId).toBe('m2'));
    expect(result.current.focusingMessage).toBe(false);
  });

  it('recarga la última página y marca leído cada vez que se abre el chat', async () => {
    const history = jest
      .fn()
      .mockResolvedValueOnce(page([message('m1', 1)], null, 1))
      .mockResolvedValueOnce(
        page([message('m1', 1), message('m2', 2)], null, 2),
      );
    const repository = buildRepository({listDirectMessageHistory: history});
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );
    expect(repository.markDirectMessageRead).toHaveBeenLastCalledWith(
      'dm-1',
      1,
    );

    await act(async () => {
      result.current.setActiveConversationId(null);
    });
    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });

    await waitFor(() => expect(history).toHaveBeenCalledTimes(2));
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(2),
    );
    expect(repository.markDirectMessageRead).toHaveBeenLastCalledWith(
      'dm-1',
      2,
    );
  });

  it('carga la página anterior y actualiza el cursor de paginación', async () => {
    const history = jest.fn(
      (
        _conversationId: string,
        before?: number,
      ): Promise<ReturnType<typeof page>> =>
        before === undefined
          ? Promise.resolve(page([message('m20', 20)], 10, 20))
          : Promise.resolve(page([message('m10', 10)], null, 10)),
    );
    const repository = buildRepository({listDirectMessageHistory: history});
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() => expect(result.current.hasOlderMessages).toBe(true));

    await act(async () => {
      await result.current.loadOlderMessages();
    });

    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(2),
    );
    expect(
      result.current.directMessageMessages['dm-1']?.map(item => item.id),
    ).toEqual(['m10', 'm20']);
    expect(result.current.hasOlderMessages).toBe(false);
    expect(history).toHaveBeenLastCalledWith('dm-1', 10);
  });

  it('recarga la conversación abierta cuando el socket se reconecta', async () => {
    let reconnect: (() => void) | undefined;
    const history = jest
      .fn()
      .mockResolvedValueOnce(page([message('m1', 1)], null, 1))
      .mockResolvedValueOnce(
        page([message('m1', 1), message('m2', 2)], null, 2),
      );
    const repository = buildRepository({
      listDirectMessageHistory: history,
      subscribeToReconnect: jest.fn(handler => {
        reconnect = handler;
        return () => {};
      }),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() => expect(history).toHaveBeenCalledTimes(1));

    await act(async () => {
      reconnect?.();
    });

    await waitFor(() => expect(history).toHaveBeenCalledTimes(2));
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(2),
    );
  });

  it('edita un mensaje directo de forma optimista', async () => {
    const ack = deferred<void>();
    const editDirectMessage = jest.fn().mockReturnValue(ack.promise);
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1, 'hola')], null, 1)),
      editDirectMessage,
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    let saved: boolean | undefined;
    await act(async () => {
      saved = await result.current.editDirectMessage(
        'dm-1',
        'm1',
        'hola editado',
      );
    });

    expect(editDirectMessage).toHaveBeenCalledWith('m1', 'hola editado');
    expect(saved).toBe(true);
    expect(result.current.directMessageMessages['dm-1']?.[0]?.text).toBe(
      'hola editado',
    );

    await act(async () => {
      ack.resolve();
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']?.[0]?.text).toBe(
        'hola editado',
      ),
    );
  });

  it('revierte la edición optimista cuando el servidor rechaza el cambio', async () => {
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1, 'hola')], null, 1)),
      editDirectMessage: jest.fn().mockRejectedValue(new Error('boom')),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    let saved: boolean | undefined;
    await act(async () => {
      saved = await result.current.editDirectMessage('dm-1', 'm1', 'otro');
    });

    expect(saved).toBe(true);
    await waitFor(() =>
      expect(result.current.error).toBe(
        'No se pudo editar el mensaje directo.',
      ),
    );
    expect(result.current.directMessageMessages['dm-1']?.[0]?.text).toBe(
      'hola',
    );
  });

  it('aplica message.updated al historial de la conversación abierta', async () => {
    let onEvent: ((event: ChannelMessageEvent) => void) | undefined;
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1, 'hola')], null, 1)),
      subscribeToDirectMessages: jest.fn(
        (
          _conversationId: string,
          handler: (event: ChannelMessageEvent) => void,
        ) => {
          onEvent = handler;
          return () => {};
        },
      ),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    expect(onEvent).toEqual(expect.any(Function));
    await act(async () => {
      onEvent?.({
        type: 'updated',
        message: {...message('m1', 1, 'editado'), editedAt: '12:01'},
      });
    });

    expect(result.current.directMessageMessages['dm-1']?.[0]).toMatchObject({
      text: 'editado',
      editedAt: '12:01',
    });
  });

  it('elimina un mensaje directo y lo retira al confirmarse', async () => {
    const deleteDirectMessage = jest.fn().mockResolvedValue(undefined);
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1)], null, 1)),
      deleteDirectMessage,
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    let failure: string | null | undefined;
    await act(async () => {
      failure = await result.current.deleteDirectMessage('dm-1', 'm1');
    });

    expect(deleteDirectMessage).toHaveBeenCalledWith('m1');
    expect(failure).toBeNull();
    expect(result.current.directMessageMessages['dm-1']).toHaveLength(0);
  });

  it('devuelve el motivo cuando no se puede eliminar', async () => {
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1)], null, 1)),
      deleteDirectMessage: jest.fn().mockRejectedValue(new Error('boom')),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    let failure: string | null | undefined;
    await act(async () => {
      failure = await result.current.deleteDirectMessage('dm-1', 'm1');
    });

    expect(failure).toBe('No se pudo eliminar el mensaje directo.');
    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);
  });

  it('retira el mensaje cuando llega message.deleted', async () => {
    let onEvent: ((event: ChannelMessageEvent) => void) | undefined;
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1)], null, 1)),
      subscribeToDirectMessages: jest.fn(
        (
          _conversationId: string,
          handler: (event: ChannelMessageEvent) => void,
        ) => {
          onEvent = handler;
          return () => {};
        },
      ),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    await act(async () => {
      onEvent?.({type: 'deleted', messageId: 'm1'});
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(0);
  });

  it('agrupa el read-state de los mensajes entrantes y omite los propios', async () => {
    let onEvent: ((event: ChannelMessageEvent) => void) | undefined;
    const markDirectMessageRead = jest.fn().mockResolvedValue(undefined);
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1)], null, 1)),
      subscribeToDirectMessages: jest.fn(
        (
          _conversationId: string,
          handler: (event: ChannelMessageEvent) => void,
        ) => {
          onEvent = handler;
          return () => {};
        },
      ),
      markDirectMessageRead,
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    markDirectMessageRead.mockClear();
    jest.useFakeTimers();
    try {
      await act(async () => {
        onEvent?.({type: 'created', message: message('m2', 2)});
        onEvent?.({type: 'created', message: message('m3', 3)});
        onEvent?.({
          type: 'created',
          message: {...message('m4', 4), isCurrentUser: true},
        });
      });

      expect(markDirectMessageRead).not.toHaveBeenCalled();

      await act(async () => {
        jest.advanceTimersByTime(DIRECT_MESSAGE_READ_DEBOUNCE_MS);
      });

      expect(markDirectMessageRead).toHaveBeenCalledTimes(1);
      expect(markDirectMessageRead).toHaveBeenCalledWith('dm-1', 3);
    } finally {
      jest.useRealTimers();
    }
  });

  it('muestra el DM como pendiente antes del ack y lo resuelve', async () => {
    let resolveSend: ((message: ChatMessage) => void) | undefined;
    const sendPromise = new Promise<ChatMessage>(resolve => {
      resolveSend = resolve;
    });
    const repository = buildRepository({
      sendDirectMessage: jest.fn(() => sendPromise),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
      result.current.handleChangeDirectMessageDraft('dm-1', 'hola');
    });

    let sending: Promise<void> | undefined;
    await act(async () => {
      sending = result.current.handleSendDirectMessage('dm-1', 'hola');
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);
    expect(result.current.directMessageMessages['dm-1']?.[0]).toMatchObject({
      text: 'hola',
      pending: true,
      isCurrentUser: true,
      conversationId: 'dm-1',
    });
    expect(result.current.directMessageDrafts['dm-1']).toBe('');

    await act(async () => {
      resolveSend?.(ownMessage('m1', 1, 'hola'));
      await sending;
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);
    expect(result.current.directMessageMessages['dm-1']?.[0]).toMatchObject({
      id: 'm1',
      text: 'hola',
      isCurrentUser: true,
    });
    expect(
      result.current.directMessageMessages['dm-1']?.[0]?.pending,
    ).toBeUndefined();
  });

  it('mantiene abierto el borrador y lo reconcilia con la conversación real', async () => {
    const draft: DirectMessageConversation = {
      ...conversation,
      id: 'draft:mateo',
      username: 'mateo',
    };
    const real: DirectMessageConversation = {
      ...conversation,
      id: 'dm-real',
      username: 'mateo',
    };
    const repository = buildRepository({
      sendDirectMessage: jest.fn().mockResolvedValue({
        ...ownMessage('m1', 1, 'hola'),
        conversationId: 'dm-real',
      }),
    });
    const {result, rerender} = await renderHook(
      ({conversations}: {conversations: DirectMessageConversation[]}) =>
        useDirectMessages(messageAuthor, conversations, repository),
      {initialProps: {conversations: [draft]}},
    );

    await act(async () => {
      result.current.setActiveConversationId('draft:mateo');
    });
    await act(async () => {
      await result.current.handleSendDirectMessage('draft:mateo', 'hola');
    });

    expect(result.current.activeConversationId).toBe('draft:mateo');
    expect(
      result.current.directMessageMessages['draft:mateo']?.[0],
    ).toMatchObject({
      id: 'm1',
      text: 'hola',
    });

    await act(async () => {
      rerender({conversations: [draft, real]});
    });

    await waitFor(() =>
      expect(result.current.activeConversationId).toBe('dm-real'),
    );
    expect(result.current.directMessageMessages['draft:mateo']).toBeUndefined();
    expect(result.current.directMessageMessages['dm-real']?.[0]).toMatchObject({
      id: 'm1',
      text: 'hola',
    });
  });

  it('no duplica el DM si el evento en vivo llega antes que el ack', async () => {
    let resolveSend: ((message: ChatMessage) => void) | undefined;
    let onEvent: ((event: ChannelMessageEvent) => void) | undefined;
    const sendPromise = new Promise<ChatMessage>(resolve => {
      resolveSend = resolve;
    });
    const repository = buildRepository({
      sendDirectMessage: jest.fn(() => sendPromise),
      subscribeToDirectMessages: jest.fn(
        (
          _conversationId: string,
          handler: (event: ChannelMessageEvent) => void,
        ) => {
          onEvent = handler;
          return () => {};
        },
      ),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    let sending: Promise<void> | undefined;
    await act(async () => {
      sending = result.current.handleSendDirectMessage('dm-1', 'hola');
    });
    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);

    await act(async () => {
      onEvent?.({type: 'created', message: ownMessage('m1', 1, 'hola')});
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);
    expect(
      result.current.directMessageMessages['dm-1']?.[0]?.pending,
    ).toBeUndefined();

    await act(async () => {
      resolveSend?.(ownMessage('m1', 1, 'hola'));
      await sending;
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(1);
    expect(result.current.directMessageMessages['dm-1']?.[0]?.id).toBe('m1');
  });

  it('avisa cuando la conversación no tiene destinatario identificable', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useDirectMessages(
        messageAuthor,
        [{...conversation, username: undefined}],
        repository,
      ),
    );

    await act(async () => {
      await result.current.handleSendDirectMessage('dm-1', 'hola');
    });

    expect(repository.sendDirectMessage).not.toHaveBeenCalled();
    expect(result.current.error).toBe(
      'No se pudo identificar al destinatario de la conversación',
    );
  });

  it('quita el pendiente y restaura el draft si falla el envío', async () => {
    const sendDirectMessage = jest.fn().mockRejectedValue(new Error('sin red'));
    const repository = buildRepository({sendDirectMessage});
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
      result.current.handleChangeDirectMessageDraft('dm-1', 'hola');
    });

    let sending: Promise<void> | undefined;
    await act(async () => {
      sending = result.current.handleSendDirectMessage('dm-1', 'hola');
      await expect(sending).rejects.toThrow('sin red');
    });

    expect(result.current.directMessageMessages['dm-1']).toHaveLength(0);
    expect(result.current.directMessageDrafts['dm-1']).toBe('hola');
    expect(result.current.error).toBe('sin red');
  });

  it('no falla la carga si el read-state rechaza', async () => {
    const repository = buildRepository({
      listDirectMessageHistory: jest
        .fn()
        .mockResolvedValue(page([message('m1', 1)], null, 1)),
      markDirectMessageRead: jest.fn().mockRejectedValue(new Error('429')),
    });
    const {result} = await renderHook(() =>
      useDirectMessages(messageAuthor, [conversation], repository),
    );

    await act(async () => {
      result.current.setActiveConversationId('dm-1');
    });
    await waitFor(() =>
      expect(result.current.directMessageMessages['dm-1']).toHaveLength(1),
    );

    expect(result.current.error).toBeNull();
  });
});

it('vincula un DM de solo archivo y preserva el texto escrito durante el envío', async () => {
  const attempt = {
    requestId: 'reserva',
    nonce: 'envio',
    filename: 'archivo.pdf',
  };
  const attachment = {uploadId: 'upload', status: 'pending' as const};
  const pending = deferred<{
    message: ChatMessage;
    reservation: {uploadId: string};
  }>();
  const sendDirectMessageWithAttachment = jest
    .fn()
    .mockReturnValue(pending.promise);
  const repository = buildRepository({sendDirectMessageWithAttachment});
  const {result} = await renderHook(() =>
    useDirectMessages(messageAuthor, [conversation], repository),
  );

  const send = result.current.sendDirectMessageWithAttachment(
    conversation.id,
    '  ',
    attempt,
  );
  expect(sendDirectMessageWithAttachment).toHaveBeenCalledWith(
    'mateo',
    '',
    attempt,
  );
  await act(async () => {
    result.current.handleChangeDirectMessageDraft(conversation.id, 'otro');
  });
  await act(async () => {
    pending.resolve({
      message: {...ownMessage('adjunto', 1, ''), attachment},
      reservation: {uploadId: 'upload'},
    });
    await send;
  });
  expect(result.current.directMessageDrafts[conversation.id]).toBe('otro');
  expect(result.current.directMessageMessages[conversation.id]).toContainEqual(
    expect.objectContaining({id: 'adjunto', attachment}),
  );
});
