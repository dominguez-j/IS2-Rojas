import {act, renderHook} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {VideoTrack} from 'livekit-client';

import type {UiSound} from '../../../shared/hooks/useUiSound';
import type {VoiceConnection} from '../model/VoiceModel';
import {VoiceProvider} from '../view/VoiceProvider';
import {useVoiceSession} from '../viewmodel/useVoiceSession';
import {
  FakeVoiceConnection,
  fakeVoiceRepository,
  firstConnection,
} from './fakes';

const mockPlays = new Map<UiSound, jest.Mock>();
const played = (sound: UiSound) => mockPlays.get(sound) ?? jest.fn();

jest.mock('../../../shared/hooks/useUiSound', () => ({
  useUiSound: (sound: UiSound) => {
    if (!mockPlays.has(sound)) mockPlays.set(sound, jest.fn());
    return mockPlays.get(sound);
  },
  useUiSoundLoop: jest.fn(),
}));

// Es el usuario local que arma `FakeVoiceConnection` al conectar.
const SELF = {username: 'nico', muted: false, isLocal: true};
const ANA = {username: 'ana', muted: false};
const LEO = {username: 'leo', muted: false};
const SCREEN = {sid: 'nico-screen'} as unknown as VideoTrack;

async function joinedWith(others: {username: string; muted: boolean}[] = []) {
  const connections: FakeVoiceConnection[] = [];
  const createConnection = (): VoiceConnection => {
    // Quienes ya estaban llegan con la conexión, antes de quedar conectado.
    const connection = new FakeVoiceConnection(others);
    connections.push(connection);
    return connection;
  };
  const wrapper = ({children}: {children: ReactNode}) => (
    <VoiceProvider
      repository={fakeVoiceRepository()}
      createConnection={createConnection}>
      {children}
    </VoiceProvider>
  );
  const view = await renderHook(() => useVoiceSession(), {wrapper});
  await act(async () => {
    await view.result.current.join({
      serverId: 'server-1',
      channelId: 'voice-1',
      channelName: 'General',
    });
  });
  mockPlays.forEach(play => play.mockClear());
  return {connection: firstConnection(connections), ...view};
}

beforeEach(() => mockPlays.clear());

describe('sonidos de la sala de voz', () => {
  it('al entrar no suena una vez por cada persona que ya estaba', async () => {
    await joinedWith([ANA, LEO]);

    expect(played('voiceJoin')).not.toHaveBeenCalled();
  });

  it('suena cuando otra persona entra o sale', async () => {
    const {connection} = await joinedWith([ANA]);

    await act(async () => connection.emitParticipants([SELF, ANA, LEO]));
    expect(played('voiceJoin')).toHaveBeenCalledTimes(1);

    await act(async () => connection.emitParticipants([SELF, LEO]));
    expect(played('voiceLeave')).toHaveBeenCalledTimes(1);
  });

  it('un cambio de estado de alguien que ya estaba no suena', async () => {
    const {connection} = await joinedWith([ANA]);

    await act(async () =>
      connection.emitParticipants([SELF, {...ANA, muted: true}]),
    );

    expect(played('voiceJoin')).not.toHaveBeenCalled();
    expect(played('voiceLeave')).not.toHaveBeenCalled();
  });

  it('al salir de la sala no suena como si se fueran los demás', async () => {
    const {result} = await joinedWith([ANA]);

    await act(async () => {
      await result.current.leave();
    });

    // Solo el propio: no uno más por cada persona que queda en la sala.
    expect(played('voiceLeave')).toHaveBeenCalledTimes(1);
    expect(played('screenShareStop')).not.toHaveBeenCalled();
  });

  it('prender la cámara suena cuando arrancó y apagarla al instante', async () => {
    const {result} = await joinedWith();

    await act(async () => {
      await result.current.toggleCamera();
    });
    expect(played('cameraOn')).toHaveBeenCalledTimes(1);

    await act(async () => {
      await result.current.toggleCamera();
    });
    expect(played('cameraOff')).toHaveBeenCalledTimes(1);
  });

  it('si la cámara no arranca no suena como prendida', async () => {
    const {connection, result} = await joinedWith();
    connection.setCameraEnabled.mockRejectedValueOnce(new Error('denied'));

    await act(async () => {
      await result.current.toggleCamera();
    });

    expect(played('cameraOn')).not.toHaveBeenCalled();
  });

  it('compartir pantalla suena al empezar y al terminar, también desde el navegador', async () => {
    const {connection} = await joinedWith();

    await act(async () =>
      connection.emitParticipants([{...SELF, screen: SCREEN}]),
    );
    expect(played('screenShareStart')).toHaveBeenCalledTimes(1);

    // El aviso "Dejar de compartir" del navegador solo quita la pista.
    await act(async () => connection.emitParticipants([SELF]));
    expect(played('screenShareStop')).toHaveBeenCalledTimes(1);
  });
});
