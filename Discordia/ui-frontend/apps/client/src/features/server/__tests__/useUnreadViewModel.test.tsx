import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {
  ChannelActivity,
  ChannelMention,
  ChannelReadState,
  ReadStateRepository,
} from '../model/ReadStateRepository';
import {
  MARK_READ_DEBOUNCE_MS,
  useUnreadViewModel,
} from '../viewmodel/useUnreadViewModel';

type Options = Parameters<typeof useUnreadViewModel>[1];

function buildRepository(states: ChannelReadState[] = []) {
  let activityHandler: ((activity: ChannelActivity) => void) | null = null;
  let mentionHandler: ((mention: ChannelMention) => void) | null = null;
  const repository = {
    listReadStates: jest.fn().mockResolvedValue(states),
    markChannelRead: jest.fn().mockResolvedValue(undefined),
    markServerRead: jest.fn().mockResolvedValue(undefined),
    subscribeToActivity: jest.fn(
      (handler: (activity: ChannelActivity) => void) => {
        activityHandler = handler;
        return jest.fn();
      },
    ),
    subscribeToMentions: jest.fn(
      (handler: (mention: ChannelMention) => void) => {
        mentionHandler = handler;
        return jest.fn();
      },
    ),
    refreshWatchedChannels: jest.fn(),
  } satisfies ReadStateRepository;
  const emitActivity = (activity: ChannelActivity) =>
    act(() => {
      activityHandler?.(activity);
    });
  const emitMention = (mention: ChannelMention) =>
    act(() => {
      mentionHandler?.(mention);
    });
  return {repository, emitActivity, emitMention};
}

const baseOptions: Options = {
  activeChannelId: null,
  serverIds: ['s1', 's2'],
  channelIds: [],
};

async function renderUnread(
  repository: ReadStateRepository | null,
  options: Partial<Options> = {},
) {
  return renderHook((props: Options) => useUnreadViewModel(repository, props), {
    initialProps: {...baseOptions, ...options},
  });
}

describe('useUnreadViewModel', () => {
  afterEach(() => {
    jest.useRealTimers();
  });

  it('marca los canales no leídos y sus servidores con el estado inicial', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true},
      {channelId: 'c2', serverId: 's1', hasUnread: false},
      {channelId: 'c3', serverId: 's2', hasUnread: false},
    ]);

    const {result} = await renderUnread(repository);

    await waitFor(() =>
      expect(result.current.unreadChannelIds.has('c1')).toBe(true),
    );
    expect(result.current.unreadChannelIds.has('c2')).toBe(false);
    expect([...result.current.unreadServerIds]).toEqual(['s1']);
  });

  it('marca un canal cuando llega actividad de otro canal', async () => {
    const {repository, emitActivity} = buildRepository();
    const {result} = await renderUnread(repository, {activeChannelId: 'c9'});
    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());

    await emitActivity({channelId: 'c1', serverId: 's2'});

    expect(result.current.unreadChannelIds.has('c1')).toBe(true);
    expect(result.current.unreadServerIds.has('s2')).toBe(true);
  });

  it('al abrir un canal lo desmarca y lo marca leído en el backend', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true},
    ]);
    const {result, rerender} = await renderUnread(repository);
    await waitFor(() =>
      expect(result.current.unreadChannelIds.has('c1')).toBe(true),
    );

    await rerender({...baseOptions, activeChannelId: 'c1'});

    expect(result.current.unreadChannelIds.has('c1')).toBe(false);
    expect(result.current.unreadServerIds.has('s1')).toBe(false);
    expect(repository.markChannelRead).toHaveBeenCalledWith('c1');
  });

  it('no marca como no leído el canal abierto aunque el estado inicial lo diga', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true},
    ]);

    const {result} = await renderUnread(repository, {activeChannelId: 'c1'});

    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());
    expect(result.current.unreadChannelIds.size).toBe(0);
  });

  it('agrupa en un solo pedido los mensajes nuevos del canal abierto', async () => {
    jest.useFakeTimers();
    const {repository, emitActivity} = buildRepository();
    const {result} = await renderUnread(repository, {activeChannelId: 'c1'});
    repository.markChannelRead.mockClear();

    await act(() => {
      result.current.markActiveChannelRead();
      result.current.markActiveChannelRead();
    });
    await emitActivity({channelId: 'c1', serverId: 's1'});
    expect(repository.markChannelRead).not.toHaveBeenCalled();

    await act(() => {
      jest.advanceTimersByTime(MARK_READ_DEBOUNCE_MS);
    });

    expect(repository.markChannelRead).toHaveBeenCalledTimes(1);
    expect(repository.markChannelRead).toHaveBeenCalledWith('c1');
    expect(result.current.unreadChannelIds.has('c1')).toBe(false);
  });

  it('al marcar un servidor como leído desmarca solo sus canales', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true},
      {channelId: 'c2', serverId: 's1', hasUnread: true},
      {channelId: 'c3', serverId: 's2', hasUnread: true},
    ]);
    const {result} = await renderUnread(repository);
    await waitFor(() => expect(result.current.unreadChannelIds.size).toBe(3));

    await act(() => {
      result.current.markServerRead('s1');
    });

    expect(repository.markServerRead).toHaveBeenCalledWith('s1');
    expect([...result.current.unreadChannelIds]).toEqual(['c3']);
    expect([...result.current.unreadServerIds]).toEqual(['s2']);
  });

  it('si falla marcar el servidor recarga los indicadores reales', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true},
    ]);
    repository.markServerRead.mockRejectedValue(new Error('sin red'));
    const {result} = await renderUnread(repository);
    await waitFor(() =>
      expect(result.current.unreadChannelIds.has('c1')).toBe(true),
    );

    await act(() => {
      result.current.markServerRead('s1');
    });

    await waitFor(() =>
      expect(repository.listReadStates).toHaveBeenCalledTimes(2),
    );
    expect(result.current.unreadChannelIds.has('c1')).toBe(true);
  });

  it('recarga el estado y los canales vigilados al cambiar los servidores', async () => {
    const {repository} = buildRepository();
    const {rerender} = await renderUnread(repository);
    await waitFor(() =>
      expect(repository.listReadStates).toHaveBeenCalledTimes(1),
    );
    expect(repository.refreshWatchedChannels).not.toHaveBeenCalled();

    await rerender({...baseOptions, serverIds: ['s1', 's2', 's3']});

    await waitFor(() =>
      expect(repository.listReadStates).toHaveBeenCalledTimes(2),
    );
    expect(repository.refreshWatchedChannels).toHaveBeenCalledTimes(1);
  });

  it('recarga los canales vigilados solo cuando aparece un canal nuevo', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: false},
      {channelId: 'c2', serverId: 's2', hasUnread: false},
    ]);
    const {rerender} = await renderUnread(repository, {channelIds: ['c1']});
    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());

    await rerender({...baseOptions, channelIds: ['c2']});
    expect(repository.refreshWatchedChannels).not.toHaveBeenCalled();

    await rerender({...baseOptions, channelIds: ['c2', 'nuevo']});
    expect(repository.refreshWatchedChannels).toHaveBeenCalledTimes(1);

    await rerender({...baseOptions, channelIds: ['c2', 'nuevo']});
    expect(repository.refreshWatchedChannels).toHaveBeenCalledTimes(1);
  });

  it('ignora los fallos del backend', async () => {
    const {repository, emitActivity} = buildRepository();
    repository.listReadStates.mockRejectedValue(new Error('sin red'));
    repository.markChannelRead.mockRejectedValue(new Error('sin red'));

    const {result} = await renderUnread(repository, {activeChannelId: 'c1'});
    await waitFor(() => expect(repository.markChannelRead).toHaveBeenCalled());
    await emitActivity({channelId: 'c2', serverId: 's1'});

    expect(result.current.unreadChannelIds.has('c2')).toBe(true);
  });

  it('sin repository no muestra indicadores', async () => {
    const {result} = await renderUnread(null, {activeChannelId: 'c1'});

    expect(result.current.unreadChannelIds.size).toBe(0);
    expect(result.current.unreadServerIds.size).toBe(0);
  });
});

describe('useUnreadViewModel con menciones', () => {
  it('marca los canales con mención desde el estado inicial', async () => {
    const {repository} = buildRepository([
      {
        channelId: 'c1',
        serverId: 's1',
        hasUnread: true,
        hasMention: true,
        mentionCount: 3,
      },
      {channelId: 'c2', serverId: 's1', hasUnread: true, hasMention: false},
    ]);

    const {result} = await renderUnread(repository);

    await waitFor(() =>
      expect(result.current.mentionChannelIds.has('c1')).toBe(true),
    );
    expect(result.current.mentionChannelIds.has('c2')).toBe(false);
    expect(result.current.mentionCountByChannel.get('c1')).toBe(3);
    expect(result.current.mentionCountByServer.get('s1')).toBe(3);
    expect([...result.current.mentionServerIds]).toEqual(['s1']);
  });

  it('marca el canal y el servidor cuando llega una mención en vivo', async () => {
    const {repository, emitMention} = buildRepository();
    const {result} = await renderUnread(repository, {activeChannelId: 'c9'});
    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());

    await emitMention({channelId: 'c1', serverId: 's2', messageId: 'm1'});
    await emitMention({channelId: 'c1', serverId: 's2', messageId: 'm1'});
    await emitMention({channelId: 'c1', serverId: 's2', messageId: 'm2'});

    expect(result.current.mentionChannelIds.has('c1')).toBe(true);
    expect(result.current.mentionServerIds.has('s2')).toBe(true);
    expect(result.current.mentionCountByChannel.get('c1')).toBe(2);
    expect(result.current.mentionCountByServer.get('s2')).toBe(2);
  });

  it('avisa cada mención nueva fuera del canal abierto, sin repetir', async () => {
    const {repository, emitMention} = buildRepository();
    const onNewMention = jest.fn();
    await renderUnread(repository, {activeChannelId: 'c9', onNewMention});
    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());

    await emitMention({channelId: 'c1', serverId: 's2', messageId: 'm1'});
    await emitMention({channelId: 'c1', serverId: 's2', messageId: 'm1'});
    await emitMention({channelId: 'c9', serverId: 's2', messageId: 'm2'});

    expect(onNewMention).toHaveBeenCalledTimes(1);
  });

  it('no cuenta una mención en el canal abierto', async () => {
    const {repository, emitMention} = buildRepository();
    const {result} = await renderUnread(repository, {activeChannelId: 'c1'});
    await waitFor(() => expect(repository.listReadStates).toHaveBeenCalled());

    await emitMention({channelId: 'c1', serverId: 's1', messageId: 'm1'});

    expect(result.current.mentionCountByChannel.has('c1')).toBe(false);
  });

  it('limpia la mención al abrir el canal', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true, hasMention: true},
    ]);
    const {result, rerender} = await renderUnread(repository);
    await waitFor(() =>
      expect(result.current.mentionChannelIds.has('c1')).toBe(true),
    );

    await rerender({...baseOptions, activeChannelId: 'c1'});

    expect(result.current.mentionChannelIds.has('c1')).toBe(false);
    expect(result.current.mentionServerIds.has('s1')).toBe(false);
    expect(result.current.mentionCountByChannel.size).toBe(0);
    expect(result.current.mentionCountByServer.size).toBe(0);
  });

  it('limpia las menciones al marcar todo el servidor como leído', async () => {
    const {repository} = buildRepository([
      {channelId: 'c1', serverId: 's1', hasUnread: true, hasMention: true},
    ]);
    const {result} = await renderUnread(repository);
    await waitFor(() =>
      expect(result.current.mentionChannelIds.has('c1')).toBe(true),
    );

    await act(() => {
      result.current.markServerRead('s1');
    });

    expect(result.current.mentionChannelIds.size).toBe(0);
    expect(result.current.mentionServerIds.size).toBe(0);
    expect(result.current.mentionCountByChannel.size).toBe(0);
    expect(result.current.mentionCountByServer.size).toBe(0);
  });
});
