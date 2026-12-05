import {act, renderHook} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {ParticipantSignals, VoiceRepository} from '../model/VoiceModel';
import {VoiceProvider} from '../view/VoiceProvider';
import {
  VOICE_PARTICIPANTS_REFRESH_MS,
  useVoiceParticipants,
} from '../viewmodel/useVoiceParticipants';
import {FakeVoiceConnection, fakeVoiceRepository} from './fakes';

function wrapperWith(
  repository: VoiceRepository,
  participantSignals?: ParticipantSignals,
) {
  const createConnection = () => new FakeVoiceConnection();
  return function Wrapper({children}: {children: ReactNode}) {
    return (
      <VoiceProvider
        repository={repository}
        createConnection={createConnection}
        participantSignals={participantSignals}>
        {children}
      </VoiceProvider>
    );
  };
}

describe('useVoiceParticipants', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  it('trae los participantes y los refresca sin recargar', async () => {
    const repository = fakeVoiceRepository();
    repository.participants
      .mockResolvedValueOnce({'voice-1': [{username: 'ana', muted: false}]})
      .mockResolvedValueOnce({'voice-1': []});

    const {result} = await renderHook(() => useVoiceParticipants('server-1'), {
      wrapper: wrapperWith(repository),
    });

    expect(repository.participants).toHaveBeenCalledWith('server-1');
    expect(result.current).toEqual({
      'voice-1': [{username: 'ana', muted: false}],
    });

    await act(async () => {
      jest.advanceTimersByTime(VOICE_PARTICIPANTS_REFRESH_MS);
    });

    expect(repository.participants).toHaveBeenCalledTimes(2);
    expect(result.current).toEqual({'voice-1': []});
  });

  it('con el aviso del servidor refresca enseguida, sin esperar al sondeo', async () => {
    const listeners = new Map<string, () => void>();
    const signals: ParticipantSignals = {
      subscribe: (serverId, listener) => {
        listeners.set(serverId, listener);
        return () => listeners.delete(serverId);
      },
    };
    const repository = fakeVoiceRepository();
    repository.participants
      .mockResolvedValueOnce({'voice-1': []})
      .mockResolvedValueOnce({'voice-1': [{username: 'ana', muted: false}]});

    const {result, unmount} = await renderHook(
      () => useVoiceParticipants('server-1'),
      {
        wrapper: wrapperWith(repository, signals),
      },
    );
    expect(result.current).toEqual({'voice-1': []});

    await act(async () => {
      listeners.get('server-1')?.();
    });

    expect(repository.participants).toHaveBeenCalledTimes(2);
    expect(result.current).toEqual({
      'voice-1': [{username: 'ana', muted: false}],
    });

    await unmount();
    expect(listeners.size).toBe(0);
  });

  it('sin servidor no consulta nada', async () => {
    const repository = fakeVoiceRepository();

    const {result} = await renderHook(() => useVoiceParticipants(null), {
      wrapper: wrapperWith(repository),
    });

    expect(repository.participants).not.toHaveBeenCalled();
    expect(result.current).toEqual({});
  });

  it('sin VoiceProvider devuelve una lista vacía', async () => {
    const {result} = await renderHook(() => useVoiceParticipants('server-1'));

    expect(result.current).toEqual({});
  });
});
