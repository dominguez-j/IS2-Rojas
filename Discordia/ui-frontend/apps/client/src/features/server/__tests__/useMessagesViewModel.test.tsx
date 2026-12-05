import {HttpMessageRepository} from '../data/HttpMessageRepository';
import {
  ChannelMessagesCache,
  type ChannelMessagesStorage,
  type ChannelMessagesSnapshot,
} from '../../../shared/cache/ChannelMessagesCache';
import type {ApiClient} from '@discordia/api-client';
import type {MessagingSocket} from '../data/MessagingSocket';
import {act, renderHook, waitFor} from '@testing-library/react-native';

import {
  MessageBlockedError,
  MessageHistoryUnavailableError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../model/ServerErrors';
import type {
  ChannelMessageEvent,
  ChatMessage,
  ServerDetail,
  ServerMember,
  ServerSummary,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {useMessagesViewModel} from '../viewmodel/useMessagesViewModel';

const servers: ServerSummary[] = [
  {
    id: 'dv',
    name: 'Devs Club',
    label: 'DV',
    color: '#3B82F6',
    ownerUsername: 'mateo',
  },
];

const detail: ServerDetail = {
  id: 'dv',
  label: 'DV',
  color: '#3B82F6',
  ownerUsername: 'mateo',
  name: 'Devs Club',
  myPermissions: [],
  categories: [
    {
      id: 'general',
      title: 'General',
      index: 0,
      channels: [
        {id: 'bienvenida', name: 'bienvenida', kind: 'announcement', index: 0},
      ],
    },
  ],
};

const initialMessages: ChatMessage[] = [
  {
    id: 'm1',
    authorId: 'nico',
    authorName: 'Nico Salas',
    authorInitials: 'NS',
    authorColor: '#10B981',
    text: 'Hola',
    time: 'Hoy a las 10:23',
  },
];

const members: ServerMember[] = [
  {
    id: 'juli',
    name: 'Juli Gómez',
    initials: 'JG',
    color: '#3B82F6',
    state: 'hidden',
  },
];

function buildRepository(): ServerRepository {
  return {
    listServers: jest.fn().mockResolvedValue(servers),
    getServerDetail: jest.fn().mockResolvedValue(detail),
    updateServer: jest.fn().mockResolvedValue(servers[0]),
    moveChannelToCategory: jest.fn().mockResolvedValue(undefined),
    reorderCategory: jest.fn().mockResolvedValue(undefined),
    deleteServer: jest.fn().mockResolvedValue(undefined),
    deleteCategory: jest.fn().mockResolvedValue(undefined),
    updateCategory: jest
      .fn()
      .mockImplementation((categoryId, input) =>
        Promise.resolve({id: categoryId, name: input.name ?? ''}),
      ),
    listServerMembers: jest.fn().mockResolvedValue(members),
    kickMember: jest.fn().mockResolvedValue(undefined),
    leaveServer: jest.fn().mockResolvedValue(undefined),
    banMember: jest.fn().mockResolvedValue(undefined),
    unbanMember: jest.fn().mockResolvedValue(undefined),
    listBans: jest.fn().mockResolvedValue([]),
    muteMember: jest.fn().mockResolvedValue({}),
    unmuteMember: jest.fn().mockResolvedValue(undefined),
    listMutedMembers: jest.fn().mockResolvedValue([]),
    listMessagesAround: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
    listMessagesAfter: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
      hasNewer: false,
    }),
    getBlockedWords: jest.fn().mockResolvedValue([]),
    updateBlockedWords: jest.fn().mockResolvedValue([]),
    listAuditLog: jest.fn().mockResolvedValue([]),
    createReport: jest.fn(),
    listReports: jest.fn().mockResolvedValue([]),
    resolveReport: jest.fn(),
    listMessages: jest.fn().mockResolvedValue({
      items: initialMessages,
      nextBefore: null,
      nextAfter: 1,
    }),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    searchMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendMessage: jest.fn().mockImplementation((_channelId, text) =>
      Promise.resolve({
        id: 'm2',
        authorId: 'aaa',
        authorName: 'aaa',
        authorInitials: 'AA',
        authorColor: '#2DD4A8',
        text,
        time: 'Ahora',
      }),
    ),
    editMessage: jest.fn().mockResolvedValue(undefined),
    deleteMessage: jest.fn().mockResolvedValue(undefined),
    toggleReaction: jest.fn().mockResolvedValue(undefined),
    listDirectMessages: jest.fn().mockResolvedValue([]),
  };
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

describe('useMessagesViewModel', () => {
  it('carga los mensajes del canal activo', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    expect(repository.listMessages).toHaveBeenCalledWith('bienvenida');
  });

  it('avisa que está yendo al mensaje buscado hasta que su página carga', async () => {
    const repository = buildRepository();
    let resolveAround: (value: unknown) => void = () => undefined;
    (repository.listMessagesAround as jest.Mock).mockReturnValue(
      new Promise(resolve => {
        resolveAround = resolve;
      }),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    expect(result.current.focusingMessage).toBe(false);

    await act(async () => {
      result.current.focusMessage('bienvenida', 'm2', 2);
    });
    expect(result.current.focusingMessage).toBe(true);

    await act(async () => {
      resolveAround({
        items: [{...initialMessages[0]!, id: 'm2', seq: 2}],
        nextBefore: null,
        nextAfter: null,
        hasNewer: false,
      });
    });

    await waitFor(() => expect(result.current.highlightedMessageId).toBe('m2'));
    expect(result.current.focusingMessage).toBe(false);
  });

  it('deja de avisar que está yendo al mensaje si la carga falla', async () => {
    const repository = buildRepository();
    (repository.listMessagesAround as jest.Mock).mockRejectedValue(
      new Error('sin red'),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.focusMessage('bienvenida', 'm2', 2);
    });

    await waitFor(() => expect(result.current.focusingMessage).toBe(false));
    expect(result.current.error).toBe('No se pudieron cargar los mensajes');
  });

  it('carga la página alrededor del resultado y lo resalta', async () => {
    const repository = buildRepository();
    const focused: ChatMessage[] = [
      {...initialMessages[0]!, id: 'm1', seq: 1},
      {...initialMessages[0]!, id: 'm2', seq: 2, text: 'hola buscado'},
      {...initialMessages[0]!, id: 'm3', seq: 3},
    ];
    (repository.listMessagesAround as jest.Mock).mockResolvedValue({
      items: focused,
      nextBefore: 1,
      nextAfter: 3,
      hasNewer: true,
    });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.focusMessage('bienvenida', 'm2', 2);
    });

    await waitFor(() => expect(result.current.highlightedMessageId).toBe('m2'));
    expect(repository.listMessagesAround).toHaveBeenCalledWith('bienvenida', 2);
    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'm2',
      'm3',
    ]);
    expect(result.current.hasNewer).toBe(true);

    (repository.listMessagesAfter as jest.Mock).mockResolvedValue({
      items: [
        {...initialMessages[0]!, id: 'm4', seq: 4},
        {...initialMessages[0]!, id: 'm5', seq: 5},
      ],
      nextBefore: 4,
      nextAfter: 5,
      hasNewer: false,
    });
    await act(async () => {
      await result.current.loadNewerMessages();
    });

    expect(repository.listMessagesAfter).toHaveBeenCalledWith('bienvenida', 3);
    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'm2',
      'm3',
      'm4',
      'm5',
    ]);
    expect(result.current.hasNewer).toBe(false);
  });

  it('conserva el aviso de mensajes nuevos al paginar desde un resultado de búsqueda', async () => {
    const repository = buildRepository();
    const focused: ChatMessage[] = [
      {...initialMessages[0]!, id: 'm1', seq: 1},
      {...initialMessages[0]!, id: 'm2', seq: 2},
      {...initialMessages[0]!, id: 'm3', seq: 3},
    ];
    (repository.listMessagesAround as jest.Mock).mockResolvedValue({
      items: focused,
      nextBefore: 1,
      nextAfter: 3,
      hasNewer: true,
    });
    (repository.listMessages as jest.Mock)
      .mockResolvedValueOnce({
        items: initialMessages,
        nextBefore: null,
        nextAfter: 1,
      })
      .mockResolvedValue({
        items: [],
        nextBefore: null,
        nextAfter: null,
      });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.focusMessage('bienvenida', 'm2', 2);
    });
    await waitFor(() => expect(result.current.highlightedMessageId).toBe('m2'));
    expect(result.current.hasNewer).toBe(true);

    // Paginar hacia atrás (o cualquier actualización de la ventana) no debe
    // borrar el aviso: sigue habiendo mensajes más nuevos fuera de la página.
    await act(async () => {
      await result.current.loadOlderMessages();
    });

    expect(result.current.hasNewer).toBe(true);

    // Tampoco se mezclan los mensajes en vivo con el tramo viejo.
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock.calls.at(
      -1,
    )![1] as (event: ChannelMessageEvent) => void;
    await act(async () => {
      onEvent({
        type: 'created',
        message: {...initialMessages[0]!, id: 'm4', seq: 4},
      });
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'm2',
      'm3',
    ]);
    expect(result.current.hasNewer).toBe(true);
  });

  it('vuelve a la página más reciente desde un mensaje viejo', async () => {
    const repository = buildRepository();
    const focused = [
      {...initialMessages[0]!, id: 'm1', seq: 1},
      {...initialMessages[0]!, id: 'm2', seq: 2},
    ];
    (repository.listMessagesAround as jest.Mock).mockResolvedValue({
      items: focused,
      nextBefore: 1,
      nextAfter: 2,
      hasNewer: true,
    });
    (repository.listMessages as jest.Mock)
      .mockResolvedValueOnce({
        items: initialMessages,
        nextBefore: null,
        nextAfter: 1,
      })
      .mockResolvedValueOnce({
        items: [
          {...initialMessages[0]!, id: 'latest-1', seq: 10},
          {...initialMessages[0]!, id: 'latest-2', seq: 11},
        ],
        nextBefore: 10,
        nextAfter: 11,
      });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.focusMessage('bienvenida', 'm2', 2);
    });
    await waitFor(() => expect(result.current.hasNewer).toBe(true));

    await act(async () => {
      await result.current.reloadLatestMessages();
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'latest-1',
      'latest-2',
    ]);
    expect(result.current.hasNewer).toBe(false);
    expect(result.current.highlightedMessageId).toBeNull();
  });

  it('no carga nada cuando el modo no es servidor', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', false),
    );

    expect(result.current.messages).toHaveLength(0);
    expect(repository.listMessages).not.toHaveBeenCalled();
  });

  it('limpia los mensajes al quedar sin canal', async () => {
    const repository = buildRepository();
    let channelId: string | null = 'bienvenida';
    const {result, rerender} = await renderHook(() =>
      useMessagesViewModel(repository, channelId, true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    channelId = null;
    await rerender(undefined);

    await waitFor(() => expect(result.current.messages).toHaveLength(0));
  });

  it('sendMessage agrega el mensaje devuelto por el repository y limpia el draft', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.setDraft('Hola grupo');
    });
    await act(async () => {
      await result.current.sendMessage();
    });

    expect(repository.sendMessage).toHaveBeenCalledWith(
      'bienvenida',
      'Hola grupo',
    );
    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages[1]).toMatchObject({
      authorName: 'Chon',
      authorInitials: 'CH',
      isCurrentUser: true,
    });
    expect(result.current.draft).toBe('');
  });

  it('sendMessage y editMessage mandan el texto codificado', async () => {
    const repository = buildRepository();
    const encode = (text: string) => text.replace(':party:', '<:party:id>');
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, undefined, encode),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.setDraft('hola :party:');
    });
    await act(async () => {
      await result.current.sendMessage();
    });
    await act(async () => {
      await result.current.editMessage('m1', 'chau :party:');
    });

    expect(repository.sendMessage).toHaveBeenCalledWith(
      'bienvenida',
      'hola <:party:id>',
    );
    expect(repository.editMessage).toHaveBeenCalledWith(
      'bienvenida',
      'm1',
      'chau <:party:id>',
    );
  });

  it('sendMessage no hace nada si el draft está vacío', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      await result.current.sendMessage();
    });

    expect(repository.sendMessage).not.toHaveBeenCalled();
  });

  it('editMessage aplica el cambio antes de que llegue el ack', async () => {
    const repository = buildRepository();
    const ack = deferred<void>();
    (repository.editMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.editMessage('m1', 'Editado');
    });

    expect(result.current.messages[0]).toMatchObject({
      text: 'Editado',
      authorName: 'Nico Salas',
      time: 'Hoy a las 10:23',
      editedAt: expect.stringMatching(/^Hoy a las \d{2}:\d{2}$/),
    });

    await act(async () => {
      ack.resolve();
    });
    await waitFor(() =>
      expect(result.current.messages[0]?.text).toBe('Editado'),
    );
  });

  it('editMessage reemplaza el mensaje y deleteMessage lo quita', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    let editFailure: string | null = 'sin asignar';
    await act(async () => {
      editFailure = await result.current.editMessage('m1', '  Editado  ');
    });
    expect(repository.editMessage).toHaveBeenCalledWith(
      'bienvenida',
      'm1',
      'Editado',
    );
    expect(editFailure).toBeNull();
    expect(result.current.messages[0]).toMatchObject({
      text: 'Editado',
      authorName: 'Nico Salas',
      time: 'Hoy a las 10:23',
      editedAt: expect.stringMatching(/^Hoy a las \d{2}:\d{2}$/),
    });

    let failure: string | null = 'sin asignar';
    await act(async () => {
      failure = await result.current.deleteMessage('m1');
    });
    expect(repository.deleteMessage).toHaveBeenCalledWith('bienvenida', 'm1');
    expect(failure).toBeNull();
    expect(result.current.messages).toHaveLength(0);
  });

  it('avisa cuando el servidor rechaza editar un mensaje ajeno', async () => {
    const repository = buildRepository();
    (repository.editMessage as jest.Mock).mockRejectedValue(
      new MessageEditForbiddenError(),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      await result.current.editMessage('m1', 'trucho');
    });

    await waitFor(() =>
      expect(result.current.error).toBe(
        'Solo podés editar tus propios mensajes.',
      ),
    );
    expect(result.current.messages[0]?.text).toBe('Hola');
  });

  it('conserva el texto ante un error de edición genérico', async () => {
    const repository = buildRepository();
    (repository.editMessage as jest.Mock).mockRejectedValue(new Error('boom'));
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      await result.current.editMessage('m1', 'Editado');
    });

    await waitFor(() =>
      expect(result.current.error).toBe('No se pudo editar el mensaje.'),
    );
    expect(result.current.messages[0]?.text).toBe('Hola');
    expect(result.current.messages[0]?.editedAt).toBeUndefined();
  });

  it('no manda la edición si el texto queda vacío', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      await result.current.editMessage('m1', '   ');
    });

    expect(repository.editMessage).not.toHaveBeenCalled();
  });

  it('avisa sin permisos cuando el servidor rechaza el borrado', async () => {
    const repository = buildRepository();
    (repository.deleteMessage as jest.Mock).mockRejectedValue(
      new MessageDeleteForbiddenError(),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    let failure: string | null = null;
    await act(async () => {
      failure = await result.current.deleteMessage('m1');
    });

    expect(failure).toBe('No tenés permisos para eliminar este mensaje.');
    expect(result.current.error).toBe(
      'No tenés permisos para eliminar este mensaje.',
    );
    expect(result.current.messages).toHaveLength(1);
  });

  it('mantiene el mensaje ante un error de borrado genérico', async () => {
    const repository = buildRepository();
    (repository.deleteMessage as jest.Mock).mockRejectedValue(
      new Error('boom'),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    let failure: string | null = null;
    await act(async () => {
      failure = await result.current.deleteMessage('m1');
    });

    expect(failure).toBe('No se pudo eliminar el mensaje.');
    expect(result.current.error).toBe('No se pudo eliminar el mensaje.');
    expect(result.current.messages).toHaveLength(1);
  });

  it('agrega los mensajes en vivo y evita duplicados', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    const live: ChatMessage = {
      id: 'm9',
      authorId: 'vale',
      authorName: 'vale',
      authorInitials: 'VA',
      authorColor: '#EC4899',
      text: 'en vivo',
      time: 'Ahora',
    };

    await act(async () => {
      onEvent({type: 'created', message: live});
      onEvent({type: 'created', message: live});
    });

    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages[1]).toMatchObject({
      id: 'm9',
      text: 'en vivo',
    });
  });

  it('conserva el authorId al completar el perfil del mensaje propio', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'profile-1',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    const own: ChatMessage = {
      id: 'm10',
      authorId: 'chon',
      authorName: 'chon',
      authorInitials: 'CH',
      authorColor: '#2DD4A8',
      isCurrentUser: true,
      text: 'mío',
      time: 'Ahora',
    };

    await act(async () => {
      onEvent({type: 'created', message: own});
    });

    expect(result.current.messages[1]).toMatchObject({
      authorId: 'chon',
      authorName: 'Chon',
      isCurrentUser: true,
    });
  });

  it('aplica la edición en vivo conservando autor, hora y perfil propio', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({
        type: 'updated',
        message: {
          id: 'm1',
          authorId: 'nico',
          authorName: 'nico',
          authorInitials: 'NI',
          authorColor: '#000000',
          text: 'Hola, corregido',
          time: 'Hoy a las 10:23',
          editedAt: 'Hoy a las 10:30',
        },
      });
    });

    expect(result.current.messages[0]).toMatchObject({
      text: 'Hola, corregido',
      editedAt: 'Hoy a las 10:30',
      authorName: 'Nico Salas',
      authorInitials: 'NS',
      authorColor: '#10B981',
    });
  });

  it('ignora la edición en vivo de un mensaje que no está cargado', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({
        type: 'updated',
        message: {...initialMessages[0]!, id: 'viejo', text: 'otro'},
      });
    });

    expect(result.current.messages).toEqual(initialMessages);
  });

  it('quita un mensaje cuando llega el evento de borrado', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({type: 'deleted', messageId: 'm1'});
    });

    expect(result.current.messages).toHaveLength(0);
  });

  it('recarga el historial ante un resync_required', async () => {
    const repository = buildRepository();
    const reloaded: ChatMessage[] = [
      {...initialMessages[0]!, id: 'm3', text: 'recargado'},
    ];
    (repository.listMessages as jest.Mock)
      .mockResolvedValueOnce({
        items: initialMessages,
        nextBefore: null,
        nextAfter: 1,
      })
      .mockResolvedValueOnce({
        items: reloaded,
        nextBefore: null,
        nextAfter: 3,
      });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({type: 'resync'});
    });

    await waitFor(() =>
      expect(repository.listMessages).toHaveBeenCalledTimes(2),
    );
    await waitFor(() =>
      expect(result.current.messages[0]).toMatchObject({text: 'recargado'}),
    );
  });

  it('se da de baja del canal al desmontar', async () => {
    const unsubscribe = jest.fn();
    const repository = buildRepository();
    (repository.subscribeToMessages as jest.Mock).mockReturnValue(unsubscribe);
    const {result, unmount} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await waitFor(() =>
      expect(repository.subscribeToMessages).toHaveBeenCalled(),
    );

    await unmount();

    expect(unsubscribe).toHaveBeenCalled();
  });

  it('expone un error si no se pueden cargar los mensajes', async () => {
    const repository = buildRepository();
    (repository.listMessages as jest.Mock).mockRejectedValue(new Error('boom'));
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() =>
      expect(result.current.error).toBe('No se pudieron cargar los mensajes'),
    );
  });

  it('expone el cursor nextBefore de la página inicial', async () => {
    const repository = buildRepository();
    (repository.listMessages as jest.Mock).mockResolvedValue({
      items: initialMessages,
      nextBefore: 4,
      nextAfter: 8,
    });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    expect(result.current.nextBefore).toBe(4);
    expect(result.current.hasOlder).toBe(true);
  });

  it('carga la página anterior con before, la prepend y no duplica', async () => {
    const repository = buildRepository();
    const older = {...initialMessages[0]!, id: 'm0', text: 'Anterior'};
    (repository.listMessages as jest.Mock)
      .mockResolvedValueOnce({
        items: initialMessages,
        nextBefore: 4,
        nextAfter: 8,
      })
      .mockResolvedValueOnce({
        items: [older, initialMessages[0]!],
        nextBefore: null,
        nextAfter: 8,
      });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      await result.current.loadOlderMessages();
    });

    expect(repository.listMessages).toHaveBeenLastCalledWith('bienvenida', 4, {
      direction: 'older',
      limit: 30,
    });
    expect(result.current.messages.map(message => message.id)).toEqual([
      'm0',
      'm1',
    ]);
    expect(result.current.hasOlder).toBe(false);
  });

  it('resetea la paginación al cambiar de canal', async () => {
    const repository = buildRepository();
    (repository.listMessages as jest.Mock).mockImplementation((id: string) =>
      Promise.resolve(
        id === 'bienvenida'
          ? {items: initialMessages, nextBefore: 4, nextAfter: 8}
          : {items: [], nextBefore: null, nextAfter: null},
      ),
    );
    let channelId = 'bienvenida';
    const {result, rerender} = await renderHook(() =>
      useMessagesViewModel(repository, channelId, true),
    );

    await waitFor(() => expect(result.current.hasOlder).toBe(true));

    channelId = 'otro';
    await rerender(undefined);

    await waitFor(() => expect(result.current.messages).toHaveLength(0));
    expect(result.current.hasOlder).toBe(false);
  });

  it('muestra el mensaje pendiente antes del ack y lo reemplaza al confirmar', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await act(async () => {
      result.current.setDraft('Hola grupo');
    });

    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages[1]).toMatchObject({
      text: 'Hola grupo',
      pending: true,
      isCurrentUser: true,
      authorName: 'Chon',
    });
    expect(result.current.draft).toBe('');

    await act(async () => {
      ack.resolve({
        id: 'real-1',
        authorId: 'chon',
        authorName: 'chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
        text: 'Hola grupo',
        time: 'Ahora',
      });
      await sending;
    });

    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages[1]).toMatchObject({
      id: 'real-1',
      text: 'Hola grupo',
      isCurrentUser: true,
    });
    expect(result.current.messages[1]?.pending).toBeUndefined();
  });

  it('reemplaza el pendiente con el evento en vivo sin duplicar', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await waitFor(() =>
      expect(repository.subscribeToMessages).toHaveBeenCalled(),
    );
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      result.current.setDraft('Hola grupo');
    });
    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    const live: ChatMessage = {
      id: 'real-1',
      authorId: 'chon',
      authorName: 'chon',
      authorInitials: 'CH',
      authorColor: '#2DD4A8',
      isCurrentUser: true,
      text: 'Hola grupo',
      time: 'Ahora',
    };

    await act(async () => {
      onEvent({type: 'created', message: live});
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'real-1',
    ]);
    expect(result.current.messages.some(message => message.pending)).toBe(
      false,
    );

    await act(async () => {
      ack.resolve(live);
      await sending;
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'real-1',
    ]);
  });

  it('hace rollback y restaura el draft si el envío falla', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await act(async () => {
      result.current.setDraft('Hola grupo');
    });

    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      ack.reject(new Error('boom'));
      await sending;
    });

    expect(result.current.messages.map(message => message.id)).toEqual(['m1']);
    expect(result.current.error).toBe('No se pudo enviar el mensaje.');
    expect(result.current.draft).toBe('Hola grupo');
  });

  it('muestra el motivo y restaura el draft cuando el mensaje tiene una palabra prohibida', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await act(async () => {
      result.current.setDraft('Hola grupo');
    });

    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      ack.reject(new MessageBlockedError());
      await sending;
    });

    expect(result.current.error).toBe(
      'Tu mensaje contiene una palabra no permitida.',
    );
    expect(result.current.draft).toBe('Hola grupo');
  });

  it('no restaura el draft si el usuario ya escribió otra cosa', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await act(async () => {
      result.current.setDraft('Hola grupo');
    });

    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      result.current.setDraft('Otra cosa');
    });

    await act(async () => {
      ack.reject(new Error('boom'));
      await sending;
    });

    expect(result.current.draft).toBe('Otra cosa');
  });

  it('no agrega el ack al canal nuevo si el envío estaba en vuelo', async () => {
    const repository = buildRepository();
    const otherChannelMessage = {
      ...initialMessages[0]!,
      id: 'otro-1',
      text: 'Otro canal',
    };
    (repository.listMessages as jest.Mock).mockImplementation((id: string) =>
      Promise.resolve(
        id === 'bienvenida'
          ? {items: initialMessages, nextBefore: null, nextAfter: 1}
          : {items: [otherChannelMessage], nextBefore: null, nextAfter: 2},
      ),
    );
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    let channelId = 'bienvenida';
    const {result, rerender} = await renderHook(() =>
      useMessagesViewModel(repository, channelId, true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await act(async () => {
      result.current.setDraft('Hola grupo');
    });

    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    channelId = 'otro';
    await rerender(undefined);

    await waitFor(() =>
      expect(result.current.messages.map(message => message.id)).toEqual([
        'otro-1',
      ]),
    );

    await act(async () => {
      ack.resolve({
        id: 'real-1',
        authorId: 'chon',
        authorName: 'chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
        text: 'Hola grupo',
        time: 'Ahora',
      });
      await sending;
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'otro-1',
    ]);
  });

  it('inserta un mensaje en vivo antes de los pendientes según el seq', async () => {
    const repository = buildRepository();
    (repository.listMessages as jest.Mock).mockResolvedValue({
      items: [{...initialMessages[0]!, seq: 1}],
      nextBefore: null,
      nextAfter: 1,
    });
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await waitFor(() =>
      expect(repository.subscribeToMessages).toHaveBeenCalled(),
    );
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      result.current.setDraft('mío');
    });
    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      onEvent({
        type: 'created',
        message: {
          id: 'a-1',
          authorId: 'ana',
          authorName: 'ana',
          authorInitials: 'AN',
          authorColor: '#EC4899',
          text: 'de A',
          time: 'Ahora',
          seq: 2,
        },
      });
    });

    expect(result.current.messages.map(message => message.text)).toEqual([
      'Hola',
      'de A',
      'mío',
    ]);
    expect(result.current.messages[2]?.pending).toBe(true);

    await act(async () => {
      ack.resolve({
        id: 'own-1',
        authorId: 'chon',
        authorName: 'chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
        text: 'mío',
        time: 'Ahora',
        seq: 3,
      });
      await sending;
    });

    expect(result.current.messages.map(message => message.text)).toEqual([
      'Hola',
      'de A',
      'mío',
    ]);
  });

  it('reordena el mensaje propio por seq al confirmar', async () => {
    const repository = buildRepository();
    (repository.listMessages as jest.Mock).mockResolvedValue({
      items: [{...initialMessages[0]!, seq: 1}],
      nextBefore: null,
      nextAfter: 1,
    });
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await waitFor(() =>
      expect(repository.subscribeToMessages).toHaveBeenCalled(),
    );
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      result.current.setDraft('mío');
    });
    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      onEvent({
        type: 'created',
        message: {
          id: 'a-1',
          authorId: 'ana',
          authorName: 'ana',
          authorInitials: 'AN',
          authorColor: '#EC4899',
          text: 'de A',
          time: 'Ahora',
          seq: 5,
        },
      });
    });

    expect(result.current.messages.map(message => message.text)).toEqual([
      'Hola',
      'de A',
      'mío',
    ]);

    await act(async () => {
      ack.resolve({
        id: 'own-1',
        authorId: 'chon',
        authorName: 'chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
        text: 'mío',
        time: 'Ahora',
        seq: 4,
      });
      await sending;
    });

    expect(result.current.messages.map(message => message.text)).toEqual([
      'Hola',
      'mío',
      'de A',
    ]);
  });

  it('no muestra error ni restaura el draft si el evento ya reemplazó el pendiente', async () => {
    const repository = buildRepository();
    const ack = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock).mockReturnValue(ack.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    await waitFor(() =>
      expect(repository.subscribeToMessages).toHaveBeenCalled(),
    );
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      result.current.setDraft('Hola grupo');
    });
    let sending!: Promise<void>;
    await act(async () => {
      sending = result.current.sendMessage();
    });

    await act(async () => {
      onEvent({
        type: 'created',
        message: {
          id: 'real-1',
          authorId: 'chon',
          authorName: 'chon',
          authorInitials: 'CH',
          authorColor: '#2DD4A8',
          isCurrentUser: true,
          text: 'Hola grupo',
          time: 'Ahora',
          seq: 3,
        },
      });
    });

    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'real-1',
    ]);

    await act(async () => {
      ack.reject(new Error('El servidor no confirmó el mensaje'));
      await sending;
    });

    expect(result.current.error).toBeNull();
    expect(result.current.draft).toBe('');
    expect(result.current.messages.map(message => message.id)).toEqual([
      'm1',
      'real-1',
    ]);
  });

  it('no restaura un draft viejo si hubo otro envío mientras tanto', async () => {
    const repository = buildRepository();
    const first = deferred<ChatMessage>();
    const second = deferred<ChatMessage>();
    (repository.sendMessage as jest.Mock)
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true, {
        authorId: 'chon',
        authorName: 'Chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
      }),
    );

    await waitFor(() => expect(result.current.messages).toHaveLength(1));

    await act(async () => {
      result.current.setDraft('Primero');
    });
    let sendingFirst!: Promise<void>;
    await act(async () => {
      sendingFirst = result.current.sendMessage();
    });

    await act(async () => {
      result.current.setDraft('Segundo');
    });
    let sendingSecond!: Promise<void>;
    await act(async () => {
      sendingSecond = result.current.sendMessage();
    });

    expect(result.current.draft).toBe('');

    await act(async () => {
      first.reject(new Error('boom'));
      await sendingFirst;
    });

    expect(result.current.draft).toBe('');
    expect(result.current.error).toBe('No se pudo enviar el mensaje.');

    await act(async () => {
      second.resolve({
        id: 'real-2',
        authorId: 'chon',
        authorName: 'chon',
        authorInitials: 'CH',
        authorColor: '#2DD4A8',
        text: 'Segundo',
        time: 'Ahora',
        seq: 4,
      });
      await sendingSecond;
    });

    expect(result.current.messages.map(message => message.text)).toEqual([
      'Hola',
      'Segundo',
    ]);
  });
});

describe('historial cacheado', () => {
  it('muestra la copia antes de la red y reemplaza mensajes/cursor con la respuesta real', async () => {
    const remote = deferred<{
      items: ChatMessage[];
      nextBefore: number | null;
      nextAfter: number;
    }>();
    const repository = buildRepository();
    repository.getCachedMessages = jest
      .fn()
      .mockResolvedValue({items: initialMessages, nextBefore: 1, nextAfter: 1});
    (repository.listMessages as jest.Mock).mockReturnValue(remote.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'c1', true),
    );
    await waitFor(() =>
      expect(result.current.messages).toEqual(initialMessages),
    );
    expect(result.current.loadingHistory).toBe(true);
    await act(async () => result.current.loadOlderMessages());
    expect(repository.listMessages).toHaveBeenCalledTimes(1);
    await act(async () =>
      remote.resolve({
        items: [{...initialMessages[0]!, id: 'fresh', text: 'Actualizado'}],
        nextBefore: 9,
        nextAfter: 10,
      }),
    );
    expect(result.current.messages.map(item => item.id)).toEqual(['fresh']);
    expect(result.current.nextBefore).toBe(9);
    expect(result.current.loadingHistory).toBe(false);
    expect(repository.subscribeToMessages).toHaveBeenCalledTimes(1);
  });

  it.each([new Error('offline'), new MessageHistoryUnavailableError()])(
    'conserva la copia solo si el error no revoca acceso: %s',
    async error => {
      const remote = deferred<never>();
      const repository = buildRepository();
      repository.getCachedMessages = jest.fn().mockResolvedValue({
        items: initialMessages,
        nextBefore: null,
        nextAfter: 1,
      });
      (repository.listMessages as jest.Mock).mockReturnValue(remote.promise);
      const {result} = await renderHook(() =>
        useMessagesViewModel(repository, 'c1', true),
      );
      await waitFor(() => expect(result.current.messages).toHaveLength(1));
      await act(async () => remote.reject(error));
      expect(result.current.messages).toEqual(
        error instanceof MessageHistoryUnavailableError ? [] : initialMessages,
      );
      expect(result.current.loadingHistory).toBe(false);
    },
  );

  it('oculta mensajes de otra cuenta aunque el channelId coincida y descarta la respuesta tardía', async () => {
    const old = deferred<{
      items: ChatMessage[];
      nextBefore: null;
      nextAfter: number;
    }>();
    const repository = buildRepository();
    repository.getCachedMessages = jest.fn().mockResolvedValue({
      items: initialMessages,
      nextBefore: null,
      nextAfter: 1,
    });
    (repository.listMessages as jest.Mock).mockReturnValue(old.promise);
    const {result, rerender} = await renderHook(
      ({repo}: {repo: ServerRepository}) =>
        useMessagesViewModel(repo, 'c1', true),
      {initialProps: {repo: repository}},
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const next = buildRepository();
    (next.listMessages as jest.Mock).mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: 1,
    });
    await rerender({repo: next});
    await waitFor(() => expect(result.current.loadingHistory).toBe(false));
    await act(async () =>
      old.resolve({items: initialMessages, nextBefore: null, nextAfter: 1}),
    );
    expect(result.current.messages).toEqual([]);
  });
});

describe('ventana canónica de mensajes por canal', () => {
  const items = (first: number, last: number): ChatMessage[] =>
    Array.from({length: last - first + 1}, (_, i) => ({
      ...initialMessages[0]!,
      id: 'm-' + (first + i),
      seq: first + i,
      text: 'Texto ' + (first + i),
    }));
  const page = (
    first: number,
    last: number,
    nextBefore: number | null = first,
  ) => ({
    items: items(first, last),
    nextBefore,
    nextAfter: last,
  });

  it('cambia entre canales calientes sin ningún render vacío ni lecturas de disco', async () => {
    const repository = buildRepository();
    const snapshots: Record<string, ReturnType<typeof page>> = {
      c1: page(71, 100),
      c2: page(201, 230),
    };
    repository.peekMessages = jest.fn(id => snapshots[id] ?? null);
    repository.getCachedMessages = jest
      .fn()
      .mockReturnValue(new Promise(() => {}));
    (repository.listMessages as jest.Mock).mockReturnValue(
      new Promise(() => {}),
    );
    const frames: {channel: string; ids: string[]}[] = [];
    const {result, rerender} = await renderHook(
      ({channel}: {channel: string}) => {
        const vm = useMessagesViewModel(repository, channel, true);
        frames.push({channel, ids: vm.messages.map(message => message.id)});
        return vm;
      },
      {initialProps: {channel: 'c1'}},
    );
    expect(frames[0]!.ids).toHaveLength(30);
    await rerender({channel: 'c2'});
    expect(result.current.messages[0]?.seq).toBe(201);
    await rerender({channel: 'c1'});
    expect(result.current.messages[0]?.seq).toBe(71);
    expect(frames.every(frame => frame.ids.length === 30)).toBe(true);
    expect(repository.getCachedMessages).not.toHaveBeenCalled();
    expect(repository.listMessages).toHaveBeenCalledTimes(3);
  });

  it('en frío consulta disco y red en paralelo y una lectura tardía no pisa la respuesta real', async () => {
    const disk = deferred<ReturnType<typeof page>>();
    const remote = deferred<ReturnType<typeof page>>();
    const repository = buildRepository();
    repository.getCachedMessages = jest.fn(() => disk.promise);
    (repository.listMessages as jest.Mock).mockReturnValue(remote.promise);
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'c1', true),
    );
    expect(repository.listMessages).toHaveBeenCalledTimes(1);
    await act(async () => remote.resolve(page(101, 150)));
    expect(result.current.messages).toHaveLength(50);
    expect(result.current.messages[0]?.seq).toBe(101);
    await act(async () => disk.resolve(page(1, 30)));
    expect(result.current.messages[0]?.seq).toBe(101);
  });

  it('un error de red no impide mostrar una copia de disco que responde después', async () => {
    const disk = deferred<ReturnType<typeof page>>();
    const repository = buildRepository();
    repository.getCachedMessages = jest.fn(() => disk.promise);
    (repository.listMessages as jest.Mock).mockRejectedValue(
      new Error('offline'),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'c1', true),
    );
    await waitFor(() => expect(result.current.error).toBeTruthy());
    await act(async () => disk.resolve(page(71, 100)));
    expect(result.current.messages).toHaveLength(30);
  });

  it('amplía desde disco mientras refresca y reemplaza por ID sin recortar la ventana visible', async () => {
    const remote = deferred<ReturnType<typeof page>>();
    const repository = buildRepository();
    repository.peekMessages = jest.fn(() => page(71, 100));
    repository.getCachedMessages = jest
      .fn()
      .mockResolvedValue(page(1, 70, null));
    (repository.listMessages as jest.Mock).mockImplementation(
      (_id: string, before?: number) =>
        before === undefined
          ? remote.promise
          : Promise.resolve(page(1, 50, null)),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'c1', true),
    );
    const unchanged = result.current.messages.find(
      message => message.seq === 98,
    );
    await act(async () => result.current.loadOlderMessages());
    expect(repository.getCachedMessages).toHaveBeenCalledWith(
      'c1',
      71,
      'older',
    );
    expect(result.current.messages).toHaveLength(60);
    const updated = page(51, 100);
    updated.items = updated.items.map(message =>
      message.seq === 95 ? {...message, text: 'Editado remoto'} : message,
    );
    await act(async () => remote.resolve(updated));
    await waitFor(() => expect(result.current.loadingHistory).toBe(false));
    expect(result.current.messages).toHaveLength(60);
    expect(
      result.current.messages.find(message => message.seq === 95)?.text,
    ).toBe('Editado remoto');
    expect(result.current.messages.find(message => message.seq === 98)).toBe(
      unchanged,
    );
    expect(
      new Set(result.current.messages.map(message => message.id)).size,
    ).toBe(60);
    expect(repository.listMessages).toHaveBeenCalledTimes(2);
  });

  it('agotar la copia local no cambia las filas y conserva la paginación del backend', async () => {
    const remote = deferred<ReturnType<typeof page>>();
    const repository = buildRepository();
    repository.peekMessages = jest.fn(() => page(71, 100));
    repository.getCachedMessages = jest.fn().mockResolvedValue(null);
    (repository.listMessages as jest.Mock).mockImplementation(
      (_id: string, before?: number) =>
        before === undefined ? remote.promise : Promise.resolve(page(41, 70)),
    );
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'c1', true),
    );
    await act(async () => result.current.loadOlderMessages());
    expect(result.current.messages).toHaveLength(30);
    expect(result.current.hasOlder).toBe(false);
    expect(repository.listMessages).toHaveBeenCalledTimes(1);
    await act(async () => remote.resolve(page(71, 100)));
    expect(result.current.hasOlder).toBe(true);
    await act(async () => result.current.loadOlderMessages());
    expect(repository.listMessages).toHaveBeenLastCalledWith('c1', 71, {
      direction: 'older',
      limit: 30,
    });
    expect(result.current.messages).toHaveLength(60);
  });

  it('una lectura antigua de otro canal no bloquea ni contamina la paginación nueva', async () => {
    const oldDisk = deferred<ReturnType<typeof page>>();
    const repository = buildRepository();
    repository.peekMessages = jest.fn(id =>
      id === 'c1' ? page(71, 100) : page(201, 230),
    );
    repository.getCachedMessages = jest.fn(id =>
      id === 'c1' ? oldDisk.promise : Promise.resolve(page(171, 200)),
    );
    (repository.listMessages as jest.Mock).mockReturnValue(
      new Promise(() => {}),
    );
    const {result, rerender} = await renderHook(
      ({channel}: {channel: string}) =>
        useMessagesViewModel(repository, channel, true),
      {initialProps: {channel: 'c1'}},
    );
    let oldRead!: Promise<void>;
    await act(async () => {
      oldRead = result.current.loadOlderMessages();
    });
    await rerender({channel: 'c2'});
    await act(async () => result.current.loadOlderMessages());
    expect(result.current.messages[0]?.seq).toBe(171);
    await act(async () => {
      oldDisk.resolve(page(1, 70));
      await oldRead;
    });
    expect(result.current.messages[0]?.seq).toBe(171);
  });
});

it('desplaza el historial de a treinta sin superar cien y permite volver hacia los mensajes recientes', async () => {
  const make = (first: number, last: number) => ({
    items: Array.from({length: last - first + 1}, (_, i) => ({
      ...initialMessages[0]!,
      id: 'row' + (first + i),
      seq: first + i,
      text: 'Texto ' + (first + i),
    })),
    nextBefore: first > 1 ? first : null,
    nextAfter: last,
  });
  const repository = buildRepository();
  repository.getCachedMessages = jest.fn().mockResolvedValue(null);
  (repository.listMessages as jest.Mock).mockImplementation(
    (_id: string, cursor?: number, options?: {direction?: string}) => {
      if (cursor === undefined) return Promise.resolve(make(151, 200));
      return Promise.resolve(
        options?.direction === 'newer'
          ? make(cursor + 1, Math.min(200, cursor + 30))
          : make(Math.max(1, cursor - 30), cursor - 1),
      );
    },
  );
  const {result} = await renderHook(() =>
    useMessagesViewModel(repository, 'c1', true),
  );
  await waitFor(() => expect(result.current.messages).toHaveLength(50));
  await act(async () => result.current.loadOlderMessages());
  expect(result.current.messages).toHaveLength(80);
  await act(async () => result.current.loadOlderMessages());
  expect(result.current.messages).toHaveLength(100);
  expect(result.current.hasNewer).toBe(true);
  expect(result.current.messages[0]?.seq).toBe(91);
  expect(result.current.messages.at(-1)?.seq).toBe(190);
  await act(async () => result.current.loadNewerMessages());
  expect(result.current.messages.length).toBeLessThanOrEqual(100);
  expect(result.current.messages.at(-1)?.seq).toBe(200);
  expect(result.current.hasNewer).toBe(false);
});

it('la vista consume exactamente la ventana canónica y refleja altas, ediciones y bajas de la caché', async () => {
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
  const raw = (seq: number, content = 'Mensaje ' + seq) => ({
    id: 'live-' + seq,
    seq,
    author: 'ana',
    content,
    createdAt: '2026-01-01T00:00:00Z',
    editedAt: null,
    channelId: 'c1',
  });
  const client = {
    request: jest.fn().mockResolvedValue({
      items: Array.from({length: 50}, (_, i) => raw(i + 1)),
      nextBefore: null,
      nextAfter: 50,
    }),
  } as unknown as ApiClient;
  const socket = {
    subscribe: jest.fn().mockReturnValue(jest.fn()),
  } as unknown as MessagingSocket;
  const repository = buildRepository();
  const data = new HttpMessageRepository(
    client,
    socket,
    repository,
    'mateo',
    new ChannelMessagesCache(storage).forAccount('mateo'),
  );
  repository.messageWindow = id => data.messageWindow(id);
  repository.peekMessages = id => data.peekMessages(id);
  repository.getCachedMessages = (id, before, direction) =>
    data.getCachedMessages(id, before, direction);
  repository.listMessages = (id, before, options) =>
    data.listMessages(id, before, options);
  repository.subscribeToMessages = (id, listener) =>
    data.subscribeToMessages(id, listener);
  const {result} = await renderHook(() =>
    useMessagesViewModel(repository, 'c1', true),
  );
  await waitFor(() => expect(result.current.messages).toHaveLength(50));
  const window = data.messageWindow('c1');
  expect(result.current.messages).toBe(window.value.items);
  const event = (socket.subscribe as jest.Mock).mock.calls[0]![1];
  await act(async () => event({type: 'created', message: raw(51)}));
  expect(result.current.messages).toBe(window.value.items);
  expect(result.current.messages.at(-1)?.id).toBe('live-51');
  await act(async () => event({type: 'updated', message: raw(51, 'Editado')}));
  expect(result.current.messages.at(-1)?.text).toBe('Editado');
  await act(async () =>
    event({type: 'deleted', messageId: 'live-51', seq: 52}),
  );
  expect(
    result.current.messages.some(message => message.id === 'live-51'),
  ).toBe(false);
});

describe('useMessagesViewModel menciones en vivo', () => {
  it('fusiona las menciones del message.created cuando el ack ya creó el mensaje', async () => {
    const repository = buildRepository();
    const existing: ChatMessage = {
      ...initialMessages[0]!,
      id: 'm2',
      seq: 2,
      text: 'hola @mateo',
      mentions: [],
    };
    (repository.listMessages as jest.Mock).mockResolvedValue({
      items: [existing],
      nextBefore: null,
      nextAfter: 2,
    });
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({
        type: 'created',
        message: {
          ...existing,
          mentions: [{kind: 'user', target: 'mateo'}],
        },
      });
    });

    expect(result.current.messages[0]).toMatchObject({
      id: 'm2',
      mentions: [{kind: 'user', target: 'mateo'}],
    });
  });

  it('actualiza las menciones cuando una edición las agrega', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useMessagesViewModel(repository, 'bienvenida', true),
    );
    await waitFor(() => expect(result.current.messages).toHaveLength(1));
    const onEvent = (repository.subscribeToMessages as jest.Mock).mock
      .calls[0]?.[1] as (event: ChannelMessageEvent) => void;

    await act(async () => {
      onEvent({
        type: 'updated',
        message: {
          ...initialMessages[0]!,
          text: 'Hola @mateo',
          mentions: [{kind: 'user', target: 'mateo'}],
        },
      });
    });

    expect(result.current.messages[0]).toMatchObject({
      text: 'Hola @mateo',
      mentions: [{kind: 'user', target: 'mateo'}],
    });
  });
});

it('conserva el borrador de canal hasta recibir el ACK del adjunto', async () => {
  const attempt = {
    requestId: 'reserva',
    nonce: 'envio',
    filename: 'archivo.pdf',
  };
  const attachment = {uploadId: 'upload', status: 'pending' as const};
  const message = {
    ...initialMessages[0]!,
    id: 'adjunto',
    text: 'con archivo',
    attachment,
  };
  const repository = buildRepository();
  repository.sendMessageWithAttachment = jest
    .fn()
    .mockRejectedValueOnce(new Error('reserva rechazada'))
    .mockResolvedValueOnce({message, reservation: {uploadId: 'upload'}});
  const {result} = await renderHook(() =>
    useMessagesViewModel(repository, 'bienvenida', true),
  );
  await act(async () => {
    result.current.setDraft('con archivo');
  });
  await act(async () => {
    await expect(
      result.current.sendMessageWithAttachment(attempt),
    ).rejects.toThrow('reserva rechazada');
  });
  expect(result.current.draft).toBe('con archivo');
  expect(result.current.messages.some(item => item.id === 'adjunto')).toBe(
    false,
  );

  await act(async () => {
    await result.current.sendMessageWithAttachment(attempt);
  });
  expect(repository.sendMessageWithAttachment).toHaveBeenNthCalledWith(
    2,
    'bienvenida',
    'con archivo',
    attempt,
  );
  expect(result.current.draft).toBe('');
  expect(result.current.messages).toContainEqual(
    expect.objectContaining({id: 'adjunto', attachment}),
  );
});
