import {act, renderHook} from '@testing-library/react-native';
import {useAudioPlayer} from 'expo-audio';

import {useUiSound, useUiSoundLoop} from '../useUiSound';

jest.mock('expo-audio', () => ({useAudioPlayer: jest.fn()}));

function mockPlayer(
  seekTo: jest.Mock = jest.fn().mockResolvedValue(undefined),
) {
  const player = {seekTo, play: jest.fn(), pause: jest.fn(), loop: false};
  jest
    .mocked(useAudioPlayer)
    .mockReturnValue(player as unknown as ReturnType<typeof useAudioPlayer>);
  return player;
}

describe('useUiSound', () => {
  it('rebobina y reproduce el sonido pedido', async () => {
    const player = mockPlayer();
    const {result} = await renderHook(() => useUiSound('voiceJoin'));

    await act(async () => result.current());

    expect(useAudioPlayer).toHaveBeenCalledTimes(1);
    expect(player.seekTo).toHaveBeenCalledWith(0);
    expect(player.play).toHaveBeenCalledTimes(1);
  });

  it('si el dispositivo no puede reproducir, lo ignora sin romper la acción', async () => {
    const player = mockPlayer(
      jest.fn().mockRejectedValue(new Error('blocked')),
    );
    const {result} = await renderHook(() => useUiSound('signIn'));

    await act(async () => {
      expect(() => result.current()).not.toThrow();
    });

    expect(player.play).not.toHaveBeenCalled();
  });
});

describe('useUiSoundLoop', () => {
  it('repite el sonido mientras está activo y lo corta al desactivarse', async () => {
    const player = mockPlayer();
    const hook = await renderHook(
      ({active}: {active: boolean}) => useUiSoundLoop('callIncoming', active),
      {initialProps: {active: false}},
    );
    expect(player.play).not.toHaveBeenCalled();

    await act(async () => hook.rerender({active: true}));
    expect(player.loop).toBe(true);
    expect(player.seekTo).toHaveBeenCalledWith(0);
    expect(player.play).toHaveBeenCalledTimes(1);

    await act(async () => hook.rerender({active: false}));
    expect(player.pause).toHaveBeenCalledTimes(1);
    expect(player.loop).toBe(false);
  });

  it('corta el sonido al desmontar', async () => {
    const player = mockPlayer();
    const hook = await renderHook(() => useUiSoundLoop('callOutgoing', true));

    await act(async () => hook.unmount());

    expect(player.pause).toHaveBeenCalledTimes(1);
  });
});
