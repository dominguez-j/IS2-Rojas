import {act, renderHook} from '@testing-library/react-native';

import {useUiSound} from '../../../shared/hooks/useUiSound';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';
import {
  MESSAGE_SOUND_COOLDOWN_MS,
  useIncomingMessageSound,
} from '../viewmodel/useIncomingMessageSound';

jest.mock('../../../shared/hooks/useUiSound', () => ({useUiSound: jest.fn()}));

const play = jest.fn();
let emit: (conversationId: string) => void = () => {};
const repository = {
  subscribeToIncomingDirectMessages: jest.fn(
    (handler: (conversationId: string) => void) => {
      emit = handler;
      return jest.fn();
    },
  ),
} as unknown as DirectMessageRepository;

type Props = {openConversationId: string | null; doNotDisturb: boolean};

async function renderSound(props: Partial<Props> = {}) {
  return renderHook(
    (current: Props) => useIncomingMessageSound({repository, ...current}),
    {initialProps: {openConversationId: null, doNotDisturb: false, ...props}},
  );
}

beforeEach(() => {
  jest.useFakeTimers();
  jest.setSystemTime(new Date('2026-12-03T12:00:00Z'));
  play.mockClear();
  jest.mocked(repository.subscribeToIncomingDirectMessages).mockClear();
  jest.mocked(useUiSound).mockReturnValue(play);
});

afterEach(() => jest.useRealTimers());

describe('useIncomingMessageSound', () => {
  it('suena con un DM de otra conversación', async () => {
    await renderSound({openConversationId: 'dm-1'});

    await act(async () => emit('dm-2'));

    expect(useUiSound).toHaveBeenCalledWith('message');
    expect(play).toHaveBeenCalledTimes(1);
  });

  it('no suena si esa conversación ya está abierta', async () => {
    await renderSound({openConversationId: 'dm-1'});

    await act(async () => emit('dm-1'));

    expect(play).not.toHaveBeenCalled();
  });

  it('en "No molestar" no suena ni con DMs ni con menciones', async () => {
    const {result} = await renderSound({doNotDisturb: true});

    await act(async () => emit('dm-2'));
    await act(async () => result.current());

    expect(play).not.toHaveBeenCalled();
  });

  it('una ráfaga de mensajes suena una sola vez', async () => {
    const {result} = await renderSound();

    await act(async () => emit('dm-2'));
    await act(async () => emit('dm-3'));
    await act(async () => result.current());
    expect(play).toHaveBeenCalledTimes(1);

    jest.setSystemTime(Date.now() + MESSAGE_SOUND_COOLDOWN_MS);
    await act(async () => emit('dm-2'));
    expect(play).toHaveBeenCalledTimes(2);
  });

  it('toma el cambio de conversación abierta sin volver a suscribirse', async () => {
    const hook = await renderSound({openConversationId: 'dm-1'});

    await act(async () =>
      hook.rerender({openConversationId: 'dm-2', doNotDisturb: false}),
    );
    await act(async () => emit('dm-2'));

    expect(play).not.toHaveBeenCalled();
    expect(repository.subscribeToIncomingDirectMessages).toHaveBeenCalledTimes(
      1,
    );
  });
});
