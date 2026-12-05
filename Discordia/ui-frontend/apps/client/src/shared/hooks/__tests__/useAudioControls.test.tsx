import {act, renderHook} from '@testing-library/react-native';

import {useAudioControls} from '../useAudioControls';
import {useUiSound, type UiSound} from '../useUiSound';

jest.mock('../useUiSound', () => ({useUiSound: jest.fn()}));

const mockPlays = new Map<UiSound, jest.Mock>();

beforeEach(() => {
  mockPlays.clear();
  jest.mocked(useUiSound).mockImplementation(sound => {
    if (!mockPlays.has(sound)) mockPlays.set(sound, jest.fn());
    return mockPlays.get(sound)!;
  });
});

const calls = (sound: UiSound) => mockPlays.get(sound)?.mock.calls.length ?? 0;

describe('useAudioControls', () => {
  it('suena al silenciarse y al volver a activar el micrófono', async () => {
    const {result} = await renderHook(() => useAudioControls());

    await act(async () => result.current.toggleMute());
    expect(result.current.muted).toBe(true);
    expect(calls('mute')).toBe(1);

    await act(async () => result.current.toggleMute());
    expect(result.current.muted).toBe(false);
    expect(calls('unmute')).toBe(1);
  });

  it('suena al ensordecerse y al dejar de estarlo, sin sumar el de silencio', async () => {
    const {result} = await renderHook(() => useAudioControls());

    await act(async () => result.current.toggleDeafen());
    expect(result.current.deafened).toBe(true);
    expect(result.current.muted).toBe(true);
    expect(calls('deafen')).toBe(1);
    expect(calls('mute')).toBe(0);

    await act(async () => result.current.toggleDeafen());
    expect(result.current.deafened).toBe(false);
    expect(calls('undeafen')).toBe(1);
  });
});
