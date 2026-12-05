import {playRemoteAudio, stopRemoteAudio} from '../data/voiceAudioSession';
import {LiveKitVoiceConnection} from '../data/LiveKitVoiceConnection';
import {ScreenShareCancelledError} from '../model/VoiceModel';
import {watchLocalSpeaking} from '../data/localSpeakingMeter';
import {limitScreenShareResolution} from '../data/screenShareSupport';

jest.mock('../data/voiceAudioSession', () => ({
  startVoiceAudio: jest.fn(async () => {}),
  stopVoiceAudio: jest.fn(async () => {}),
  playRemoteAudio: jest.fn(),
  stopRemoteAudio: jest.fn(),
}));

jest.mock('../data/localSpeakingMeter', () => ({
  watchLocalSpeaking: jest.fn(() => null),
}));

jest.mock('../data/screenShareSupport', () => ({
  deviceSupportsScreenShare: jest.fn(() => true),
  screenSharePublishOptions: {simulcast: false},
  limitScreenShareResolution: jest.fn(async () => {}),
}));

// Sala falsa de LiveKit: guarda los listeners para poder disparar eventos desde el test.
jest.mock('livekit-client', () => {
  class FakeRoom {
    static last: FakeRoom;
    listeners = new Map<string, ((...args: unknown[]) => void)[]>();
    remoteParticipants = new Map<string, unknown>();
    localParticipant = {
      identity: 'nico',
      isMicrophoneEnabled: true,
      isSpeaking: false,
      camera: undefined as unknown,
      screen: undefined as unknown,
      setMicrophoneEnabled: jest.fn(async () => {}),
      setCameraEnabled: jest.fn(async () => {}),
      setScreenShareEnabled: jest.fn(async () => {}),
      setAttributes: jest.fn(async () => {}),
      screenAudio: undefined as unknown,
      getTrackPublication(source: string) {
        if (source === 'screen_share') return this.screen;
        if (source === 'screen_share_audio') return this.screenAudio;
        return source === 'camera' ? this.camera : undefined;
      },
    };
    connect = jest.fn(async () => {});
    disconnect = jest.fn(async () => {});

    constructor() {
      FakeRoom.last = this;
    }

    on(event: string, listener: (...args: unknown[]) => void) {
      this.listeners.set(event, [
        ...(this.listeners.get(event) ?? []),
        listener,
      ]);
      return this;
    }

    off(event: string, listener: (...args: unknown[]) => void) {
      this.listeners.set(
        event,
        (this.listeners.get(event) ?? []).filter(l => l !== listener),
      );
      return this;
    }

    emit(event: string, ...args: unknown[]) {
      for (const listener of this.listeners.get(event) ?? []) listener(...args);
    }
  }

  return {
    Room: FakeRoom,
    RoomEvent: new Proxy({}, {get: (_target, name) => String(name)}),
    Track: {
      Source: {
        Camera: 'camera',
        Microphone: 'microphone',
        ScreenShare: 'screen_share',
        ScreenShareAudio: 'screen_share_audio',
      },
    },
  };
});

type FakeRoom = {
  emit(event: string, ...args: unknown[]): void;
  remoteParticipants: Map<string, unknown>;
  localParticipant: {
    camera: unknown;
    screen: unknown;
    setCameraEnabled: jest.Mock;
    setScreenShareEnabled: jest.Mock;
  };
};

type FakePublication = {isMuted: boolean; videoTrack?: unknown};

/** Participante remoto falso, con o sin cámara, pantalla y audio de pantalla publicados. */
function remote(
  identity: string,
  camera?: FakePublication,
  screen?: FakePublication,
  screenAudio?: FakePublication,
) {
  const publications: Record<string, FakePublication | undefined> = {
    camera,
    screen_share: screen,
    screen_share_audio: screenAudio,
  };
  return {
    identity,
    isMicrophoneEnabled: true,
    isSpeaking: false,
    setVolume: jest.fn((_volume: number, _source: string) => {}),
    getTrackPublication: (source: string) => publications[source],
  };
}

/** Volúmenes que se le pusieron a una fuente de audio del participante, en orden. */
function volumes(
  participant: ReturnType<typeof remote>,
  source: string,
): number[] {
  return participant.setVolume.mock.calls
    .filter(([, called]) => called === source)
    .map(([volume]) => volume);
}

function lastRoom(): FakeRoom {
  return (jest.requireMock('livekit-client') as {Room: {last: FakeRoom}}).Room
    .last;
}

async function connected(options = {muted: false, deafened: false}) {
  const connection = new LiveKitVoiceConnection();
  await connection.connect(
    {url: 'wss://livekit.test', token: 'token'},
    options,
  );
  return {connection, room: lastRoom()};
}

describe('LiveKitVoiceConnection', () => {
  beforeEach(() => jest.clearAllMocks());

  it('reproduce el audio de quien se suscribe a la sala', async () => {
    const {room} = await connected();
    const track = {kind: 'audio'};

    room.emit('TrackSubscribed', track);

    expect(playRemoteAudio).toHaveBeenCalledWith(track);
  });

  it('deja de reproducir la pista cuando se desuscribe', async () => {
    const {room} = await connected();
    const track = {kind: 'audio'};
    room.emit('TrackSubscribed', track);

    room.emit('TrackUnsubscribed', track);

    expect(stopRemoteAudio).toHaveBeenCalledWith(track);
  });

  it('suelta todo el audio de los demás al salir de la sala', async () => {
    const {connection, room} = await connected();
    const first = {kind: 'audio'};
    const second = {kind: 'audio'};
    room.emit('TrackSubscribed', first);
    room.emit('TrackSubscribed', second);

    await connection.disconnect();

    expect(stopRemoteAudio).toHaveBeenCalledWith(first);
    expect(stopRemoteAudio).toHaveBeenCalledWith(second);
  });

  it('suelta el audio si la sala se cae sola', async () => {
    const {room} = await connected();
    const track = {kind: 'audio'};
    room.emit('TrackSubscribed', track);

    room.emit('Disconnected');

    expect(stopRemoteAudio).toHaveBeenCalledWith(track);
  });

  it('entrando ensordecido, silencia a quien llega después', async () => {
    const {room} = await connected({muted: false, deafened: true});
    const participant = remote('vale');
    room.remoteParticipants.set('vale', participant);

    room.emit('TrackSubscribed', {kind: 'audio'});

    expect(participant.setVolume).toHaveBeenCalledWith(0, 'microphone');
    expect(participant.setVolume).toHaveBeenCalledWith(0, 'screen_share_audio');
  });

  it('silencia y vuelve a escuchar a un participante solo en este cliente', async () => {
    const {connection, room} = await connected();
    const participant = remote('vale');
    room.remoteParticipants.set('vale', participant);

    connection.setParticipantMuted('vale', true);
    connection.setParticipantMuted('vale', false);

    expect(volumes(participant, 'microphone')).toEqual([0, 1]);
    // Silenciar a la persona no toca el audio de su pantalla.
    expect(volumes(participant, 'screen_share_audio')).toEqual([1, 1]);
  });

  it('no restaura el volumen individual mientras sigue ensordecido', async () => {
    const {connection, room} = await connected({muted: false, deafened: true});
    const participant = remote('vale');
    room.remoteParticipants.set('vale', participant);

    connection.setParticipantMuted('vale', true);
    connection.setParticipantMuted('vale', false);

    expect(volumes(participant, 'microphone').at(-1)).toBe(0);
  });

  it('prende y apaga la cámara propia en la sala', async () => {
    const {connection, room} = await connected();

    await connection.setCameraEnabled(true);
    await connection.setCameraEnabled(false);

    expect(room.localParticipant.setCameraEnabled).toHaveBeenNthCalledWith(
      1,
      true,
    );
    expect(room.localParticipant.setCameraEnabled).toHaveBeenNthCalledWith(
      2,
      false,
    );
  });

  it('informa la pista de la cámara de quien la transmite', async () => {
    const {connection, room} = await connected();
    const listener = jest.fn();
    connection.onParticipantsChanged(listener);
    const anaCam = {sid: 'ana-cam'};
    room.remoteParticipants.set(
      'ana',
      remote('ana', {isMuted: false, videoTrack: anaCam}),
    );

    room.emit('TrackSubscribed', {kind: 'video'});

    expect(listener).toHaveBeenLastCalledWith([
      expect.objectContaining({username: 'nico', video: undefined}),
      expect.objectContaining({username: 'ana', video: anaCam}),
    ]);
  });

  it('con la cámara pausada o sin suscribir no informa video', async () => {
    const {connection, room} = await connected();
    const listener = jest.fn();
    connection.onParticipantsChanged(listener);
    room.remoteParticipants.set(
      'ana',
      remote('ana', {isMuted: true, videoTrack: {sid: 'x'}}),
    );
    room.remoteParticipants.set('vale', remote('vale', {isMuted: false}));

    room.emit('TrackMuted');

    const [, ana, vale] = listener.mock.lastCall[0];
    expect(ana.video).toBeUndefined();
    expect(vale.video).toBeUndefined();
  });

  it('incluye la cámara propia cuando se publica', async () => {
    const {connection, room} = await connected();
    const listener = jest.fn();
    connection.onParticipantsChanged(listener);
    const ownCam = {sid: 'nico-cam'};
    room.localParticipant.camera = {isMuted: false, videoTrack: ownCam};

    room.emit('LocalTrackPublished');

    expect(listener).toHaveBeenLastCalledWith([
      expect.objectContaining({username: 'nico', isLocal: true, video: ownCam}),
    ]);
  });

  describe('compartir pantalla', () => {
    it('pide también el audio de lo compartido y deja de compartir', async () => {
      const {connection, room} = await connected();

      await connection.setScreenShareEnabled(true);
      await connection.setScreenShareEnabled(false);

      expect(
        room.localParticipant.setScreenShareEnabled,
      ).toHaveBeenNthCalledWith(1, true, {audio: true}, {simulcast: false});
      expect(
        room.localParticipant.setScreenShareEnabled,
      ).toHaveBeenNthCalledWith(2, false, {audio: true}, {simulcast: false});
    });

    it('limita la resolución de la pantalla recién publicada', async () => {
      const {connection, room} = await connected();
      const videoTrack = {sid: 'screen'};
      room.localParticipant.setScreenShareEnabled.mockResolvedValueOnce({
        videoTrack,
      });

      await connection.setScreenShareEnabled(true);
      await connection.setScreenShareEnabled(false);

      expect(limitScreenShareResolution).toHaveBeenCalledTimes(1);
      expect(limitScreenShareResolution).toHaveBeenCalledWith(videoTrack);
    });

    it('informa la pantalla aparte de la cámara', async () => {
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      const anaCam = {sid: 'ana-cam'};
      const anaScreen = {sid: 'ana-screen'};
      room.remoteParticipants.set(
        'ana',
        remote(
          'ana',
          {isMuted: false, videoTrack: anaCam},
          {isMuted: false, videoTrack: anaScreen},
        ),
      );

      room.emit('TrackSubscribed', {kind: 'video'});

      expect(listener).toHaveBeenLastCalledWith([
        expect.objectContaining({username: 'nico', screen: undefined}),
        expect.objectContaining({
          username: 'ana',
          video: anaCam,
          screen: anaScreen,
        }),
      ]);
    });

    it('incluye la pantalla propia mientras está publicada', async () => {
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      const ownScreen = {sid: 'nico-screen'};
      room.localParticipant.screen = {isMuted: false, videoTrack: ownScreen};

      room.emit('LocalTrackPublished');
      expect(listener).toHaveBeenLastCalledWith([
        expect.objectContaining({username: 'nico', screen: ownScreen}),
      ]);

      // Cortarla desde el aviso del navegador despublica la pista.
      room.localParticipant.screen = undefined;
      room.emit('LocalTrackUnpublished');
      expect(listener).toHaveBeenLastCalledWith([
        expect.objectContaining({username: 'nico', screen: undefined}),
      ]);
    });

    it.each([
      [
        'en web',
        Object.assign(new Error('Permission denied'), {
          name: 'NotAllowedError',
        }),
      ],
      ['en Android', {name: 'Error', message: 'NotAllowedError'}],
    ])(
      'cerrar el selector %s se informa como cancelado',
      async (_platform, cause) => {
        const {connection, room} = await connected();
        room.localParticipant.setScreenShareEnabled.mockRejectedValueOnce(
          cause,
        );

        await expect(
          connection.setScreenShareEnabled(true),
        ).rejects.toBeInstanceOf(ScreenShareCancelledError);
      },
    );

    it('si lo bloquea el sistema operativo es un error, no una cancelación', async () => {
      const {connection, room} = await connected();
      const cause = Object.assign(new Error('Permission denied by system'), {
        name: 'NotAllowedError',
      });
      room.localParticipant.setScreenShareEnabled.mockRejectedValueOnce(cause);

      await expect(connection.setScreenShareEnabled(true)).rejects.toBe(cause);
    });

    it('informa si la pantalla de otro trae audio', async () => {
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      const screen = {isMuted: false, videoTrack: {sid: 'ana-screen'}};
      room.remoteParticipants.set(
        'ana',
        remote('ana', undefined, screen, {isMuted: false}),
      );
      room.remoteParticipants.set('vale', remote('vale', undefined, screen));

      room.emit('TrackPublished');

      const [, ana, vale] = listener.mock.lastCall[0];
      expect(ana.screenAudio).toBe(true);
      expect(vale.screenAudio).toBe(false);
    });

    it('silencia y vuelve a escuchar la pantalla de otro sin tocar su micrófono', async () => {
      const {connection, room} = await connected();
      const participant = remote('ana');
      room.remoteParticipants.set('ana', participant);

      connection.setScreenAudioMuted('ana', true);
      connection.setScreenAudioMuted('ana', false);

      expect(volumes(participant, 'screen_share_audio')).toEqual([0, 1]);
      expect(volumes(participant, 'microphone')).toEqual([1, 1]);
    });

    it('ensordecer también corta el audio de las pantallas', async () => {
      const {connection, room} = await connected();
      const participant = remote('ana');
      room.remoteParticipants.set('ana', participant);

      connection.setDeafened(true);

      expect(volumes(participant, 'screen_share_audio').at(-1)).toBe(0);
      expect(volumes(participant, 'microphone').at(-1)).toBe(0);
    });
  });

  describe('indicador de hablando propio', () => {
    const microphone = {source: 'microphone', audioTrack: {sid: 'mic'}};

    /** Conecta con un medidor local falso y devuelve cómo dispararlo. */
    async function withLocalMeter() {
      const stop = jest.fn();
      let report: (speaking: boolean) => void = () => {};
      jest.mocked(watchLocalSpeaking).mockImplementation((_track, onChange) => {
        report = onChange;
        return stop;
      });
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      room.emit('LocalTrackPublished', microphone);
      const local = () => listener.mock.lastCall[0][0];
      return {connection, room, stop, local, report: (v: boolean) => report(v)};
    }

    it('usa la medición local del micrófono en vez de esperar al servidor', async () => {
      const {local, report} = await withLocalMeter();

      report(true);
      expect(local()).toEqual(expect.objectContaining({speaking: true}));

      report(false);
      expect(local()).toEqual(expect.objectContaining({speaking: false}));
    });

    it('con el micrófono silenciado no se muestra hablando', async () => {
      const {room, local, report} = await withLocalMeter();
      (
        room.localParticipant as unknown as {isMicrophoneEnabled: boolean}
      ).isMicrophoneEnabled = false;

      report(true);

      expect(local()).toEqual(expect.objectContaining({speaking: false}));
    });

    it('deja de medir al salir de la sala', async () => {
      const {connection, stop} = await withLocalMeter();

      await connection.disconnect();

      expect(stop).toHaveBeenCalled();
    });

    it('sin medición local sigue el dato del servidor', async () => {
      jest.mocked(watchLocalSpeaking).mockReturnValue(null);
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      (room.localParticipant as unknown as {isSpeaking: boolean}).isSpeaking =
        true;

      room.emit('LocalTrackPublished', microphone);
      room.emit('ActiveSpeakersChanged');

      expect(listener.mock.lastCall[0][0]).toEqual(
        expect.objectContaining({speaking: true}),
      );
    });
  });

  describe('ensordecido', () => {
    const attributesOf = (room: FakeRoom) =>
      (room.localParticipant as unknown as {setAttributes: jest.Mock})
        .setAttributes;

    it('lo publica al entrar y cada vez que cambia, para la sala y la barra', async () => {
      const {connection, room} = await connected({
        muted: false,
        deafened: true,
      });
      expect(attributesOf(room)).toHaveBeenLastCalledWith({deafened: 'true'});

      connection.setDeafened(false);

      expect(attributesOf(room)).toHaveBeenLastCalledWith({deafened: 'false'});
    });

    it('lo informa del propio participante y del atributo de los demás', async () => {
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      room.remoteParticipants.set('ana', {
        ...remote('ana'),
        attributes: {deafened: 'true'},
      });

      connection.setDeafened(true);

      const [nico, ana] = listener.mock.lastCall[0];
      expect(nico).toEqual(expect.objectContaining({deafened: true}));
      expect(ana).toEqual(expect.objectContaining({deafened: true}));
    });

    it('si no puede publicarlo sigue funcionando', async () => {
      const {connection, room} = await connected();
      attributesOf(room).mockRejectedValueOnce(new Error('sin permiso'));

      expect(() => connection.setDeafened(true)).not.toThrow();
    });
  });

  describe('audio de la pantalla propia', () => {
    function withScreenAudio(room: FakeRoom, isMuted: boolean) {
      const publication = {
        isMuted,
        mute: jest.fn(async () => {}),
        unmute: jest.fn(async () => {}),
      };
      (room.localParticipant as unknown as {screenAudio: unknown}).screenAudio =
        publication;
      return publication;
    }

    it('lo corta para todos y lo vuelve a transmitir sin dejar de compartir', async () => {
      const {connection, room} = await connected();
      const publication = withScreenAudio(room, false);

      await connection.setOwnScreenAudioMuted(true);
      expect(publication.mute).toHaveBeenCalledTimes(1);

      await connection.setOwnScreenAudioMuted(false);
      expect(publication.unmute).toHaveBeenCalledTimes(1);
    });

    it('lo informa aunque esté cortado, para poder volver a transmitirlo', async () => {
      const {connection, room} = await connected();
      const listener = jest.fn();
      connection.onParticipantsChanged(listener);
      withScreenAudio(room, true);

      room.emit('TrackMuted');

      expect(listener.mock.lastCall[0][0]).toEqual(
        expect.objectContaining({screenAudio: true, screenAudioMuted: true}),
      );
    });

    it('sin audio de pantalla no hace nada', async () => {
      const {connection} = await connected();

      await expect(connection.setOwnScreenAudioMuted(true)).resolves.toBe(
        undefined,
      );
    });
  });
});
