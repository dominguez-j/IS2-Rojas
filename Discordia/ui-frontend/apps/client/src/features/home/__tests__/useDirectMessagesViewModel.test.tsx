import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {
  ServerDetail,
  ServerMember,
  ServerSummary,
} from '../../server/model/ServerModel';
import type {ServerRepository} from '../../server/model/ServerRepository';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';
import {useDirectMessagesViewModel} from '../viewmodel/useDirectMessagesViewModel';

function buildRepository(
  overrides: Partial<ServerRepository> = {},
): ServerRepository {
  return {
    listServers: jest.fn().mockResolvedValue([] as ServerSummary[]),
    getServerDetail: jest.fn().mockResolvedValue({} as ServerDetail),
    updateServer: jest.fn(),
    moveChannelToCategory: jest.fn(),
    reorderCategory: jest.fn(),
    deleteServer: jest.fn(),
    deleteCategory: jest.fn(),
    updateCategory: jest.fn(),
    listServerMembers: jest.fn().mockResolvedValue([] as ServerMember[]),
    kickMember: jest.fn(),
    leaveServer: jest.fn(),
    banMember: jest.fn(),
    unbanMember: jest.fn(),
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
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
    searchMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendMessage: jest.fn(),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    editMessage: jest.fn(),
    deleteMessage: jest.fn(),
    toggleReaction: jest.fn(),
    listDirectMessages: jest.fn().mockResolvedValue([]),
    ...overrides,
  };
}

function buildDirectMessageRepository(
  overrides: Partial<DirectMessageRepository> = {},
): DirectMessageRepository {
  return {
    listDirectMessages: jest.fn().mockResolvedValue([]),
    listDirectMessageHistory: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
    listDirectMessageHistoryAround: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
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

describe('useDirectMessagesViewModel', () => {
  it('carga las conversaciones de mensajes directos', async () => {
    const conversations = [
      {
        id: 'juli',
        name: 'Juli',
        initials: 'JG',
        color: '#3B82F6',
        state: 'online' as const,
      },
    ];
    const repository = buildRepository({
      listDirectMessages: jest.fn().mockResolvedValue(conversations),
    });

    const {result} = await renderHook(() =>
      useDirectMessagesViewModel(repository),
    );

    await waitFor(() => expect(result.current.directMessages).toHaveLength(1));
    expect(repository.listDirectMessages).toHaveBeenCalled();
  });

  it('expone un error si no se pueden cargar', async () => {
    const repository = buildRepository({
      listDirectMessages: jest.fn().mockRejectedValue(new Error('boom')),
    });

    const {result} = await renderHook(() =>
      useDirectMessagesViewModel(repository),
    );

    await waitFor(() =>
      expect(result.current.error).toBe(
        'No se pudieron cargar los mensajes directos',
      ),
    );
  });

  it('refresca el listado de conversaciones al reconectar', async () => {
    let reconnect: (() => void) | undefined;
    const directMessageRepository = buildDirectMessageRepository({
      subscribeToReconnect: jest.fn(handler => {
        reconnect = handler;
        return () => {};
      }),
    });
    const repository = buildRepository();

    await renderHook(() =>
      useDirectMessagesViewModel(repository, directMessageRepository),
    );

    await waitFor(() =>
      expect(directMessageRepository.listDirectMessages).toHaveBeenCalledTimes(
        1,
      ),
    );

    await act(async () => {
      reconnect?.();
    });

    await waitFor(() =>
      expect(directMessageRepository.listDirectMessages).toHaveBeenCalledTimes(
        2,
      ),
    );
  });
});
