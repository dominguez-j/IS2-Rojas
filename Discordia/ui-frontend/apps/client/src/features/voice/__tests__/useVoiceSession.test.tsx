import {act, renderHook} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {VideoTrack} from 'livekit-client';

import {
  ScreenShareCancelledError,
  type VoiceConnection,
  type VoiceRepository,
} from '../model/VoiceModel';
import {VoiceProvider} from '../view/VoiceProvider';
import {
  PRIVATE_CALL_CONNECT_ERROR,
  useVoiceSession,
  type VoiceRoomTarget,
} from '../viewmodel/useVoiceSession';
import {
  FakeVoiceConnection,
  fakeVoiceRepository,
  firstConnection,
} from './fakes';

const SERVER_CHANNEL: VoiceRoomTarget = {
  serverId: 'server-1',
  channelId: 'voice-1',
  channelName: 'General',
};

const DM_CALL: VoiceRoomTarget = {
  serverId: '',
  channelId: 'dm:dm-1',
  channelName: 'ana',
  call: {callId: 'call-1', conversationId: 'dm-1', peerUsername: 'ana'},
};

const DM_ACCESS = {url: 'wss://dm.test', token: 'dm-token'};

async function setup({
  repository = fakeVoiceRepository(),
  configure = () => {},
}: {
  repository?: VoiceRepository;
  /** Se llama con cada conexión nueva, antes de que el test la use. */
  configure?: (connection: FakeVoiceConnection) => void;
} = {}) {
  const connections: FakeVoiceConnection[] = [];
  const createConnection = (): VoiceConnection => {
    const connection = new FakeVoiceConnection();
    configure(connection);
    connections.push(connection);
    return connection;
  };
  const wrapper = ({children}: {children: ReactNode}) => (
    <VoiceProvider repository={repository} createConnection={createConnection}>
      {children}
    </VoiceProvider>
  );
  const view = await renderHook(() => useVoiceSession(), {wrapper});
  return {repository, connections, ...view};
}

describe('useVoiceSession', () => {
  describe('join', () => {
    it('con acceso propio usa ese acceso en vez del del canal', async () => {
      const {repository, connections, result} = await setup();
      const access = jest.fn(async () => DM_ACCESS);

      let joined = false;
      await act(async () => {
        joined = await result.current.join(DM_CALL, {access});
      });

      expect(joined).toBe(true);
      expect(access).toHaveBeenCalledTimes(1);
      expect(repository.join).not.toHaveBeenCalled();
      expect(firstConnection(connections).connect).toHaveBeenCalledWith(
        DM_ACCESS,
        {
          muted: false,
          deafened: false,
        },
      );
      expect(result.current.status).toBe('connected');
      expect(result.current.room).toEqual(DM_CALL);
    });

    it('sin opciones entra al canal de servidor con el acceso del repository', async () => {
      const {repository, result} = await setup();

      await act(async () => {
        await result.current.join(SERVER_CHANNEL);
      });

      expect(repository.join).toHaveBeenCalledWith('server-1', 'voice-1');
      expect(result.current.room).toEqual(SERVER_CHANNEL);
    });

    it('con camera prende la cámara al conectar', async () => {
      const {connections, result} = await setup();

      await act(async () => {
        await result.current.join(DM_CALL, {
          access: async () => DM_ACCESS,
          camera: true,
        });
      });

      expect(
        firstConnection(connections).setCameraEnabled,
      ).toHaveBeenCalledWith(true);
      expect(result.current.cameraOn).toBe(true);
      expect(result.current.error).toBeNull();
    });

    it('si la cámara no se puede prender se queda en la sala solo con audio y avisa', async () => {
      const {connections, result} = await setup({
        configure: connection =>
          connection.setCameraEnabled.mockRejectedValueOnce(
            new Error('NotAllowedError'),
          ),
      });

      let joined = false;
      await act(async () => {
        joined = await result.current.join(DM_CALL, {
          access: async () => DM_ACCESS,
          camera: true,
        });
      });

      expect(joined).toBe(true);
      expect(result.current.status).toBe('connected');
      expect(result.current.room).toEqual(DM_CALL);
      expect(result.current.cameraOn).toBe(false);
      expect(result.current.error).toEqual({
        channelId: 'dm:dm-1',
        message:
          'No se pudo prender la cámara. Revisá el permiso de la cámara.',
      });
      expect(firstConnection(connections).disconnect).not.toHaveBeenCalled();
    });

    it('si una llamada privada no conecta avisa con su motivo y no queda en sala', async () => {
      const {result} = await setup({
        configure: connection =>
          connection.connect.mockRejectedValueOnce(new Error('ICE failed')),
      });

      let joined = true;
      await act(async () => {
        joined = await result.current.join(DM_CALL, {
          access: async () => DM_ACCESS,
        });
      });

      expect(joined).toBe(false);
      expect(result.current.room).toBeNull();
      expect(result.current.status).toBe('idle');
      expect(result.current.error).toEqual({
        channelId: 'dm:dm-1',
        message: PRIVATE_CALL_CONNECT_ERROR,
      });
    });
  });

  describe('leave', () => {
    it('en una llamada privada la termina en el servidor', async () => {
      const {repository, connections, result} = await setup();
      await act(async () => {
        await result.current.join(DM_CALL, {access: async () => DM_ACCESS});
      });

      await act(async () => {
        await result.current.leave();
      });

      expect(repository.endCall).toHaveBeenCalledWith('call-1');
      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
      expect(result.current.room).toBeNull();
    });

    it('en un canal de servidor no termina ninguna llamada', async () => {
      const {repository, result} = await setup();
      await act(async () => {
        await result.current.join(SERVER_CHANNEL);
      });

      await act(async () => {
        await result.current.leave();
      });

      expect(repository.endCall).not.toHaveBeenCalled();
    });

    it('si el servidor no responde al terminar, igual se sale de la sala', async () => {
      const repository = fakeVoiceRepository({
        endCall: jest.fn().mockRejectedValue(new Error('network')),
      });
      const {connections, result} = await setup({repository});
      await act(async () => {
        await result.current.join(DM_CALL, {access: async () => DM_ACCESS});
      });

      await act(async () => {
        await result.current.leave();
      });

      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
      expect(result.current.room).toBeNull();
    });
  });

  describe('compartir pantalla', () => {
    const SELF = {username: 'nico', muted: false, isLocal: true};
    const SCREEN = {sid: 'nico-screen'} as unknown as VideoTrack;

    async function joined(
      configure?: (connection: FakeVoiceConnection) => void,
    ) {
      const view = await setup({configure});
      await act(async () => {
        await view.result.current.join(SERVER_CHANNEL);
      });
      return {...view, connection: firstConnection(view.connections)};
    }

    it('se ofrece recién con la sala conectada y si el dispositivo puede', async () => {
      const {result} = await setup();
      expect(result.current.screenShareAvailable).toBe(false);

      await act(async () => {
        await result.current.join(SERVER_CHANNEL);
      });
      expect(result.current.screenShareAvailable).toBe(true);

      const unsupported = await joined(connection =>
        connection.canShareScreen.mockReturnValue(false),
      );
      expect(unsupported.result.current.screenShareAvailable).toBe(false);
    });

    it('comparte y deja de compartir según la pista publicada', async () => {
      const {connection, result} = await joined();

      await act(async () => {
        await result.current.toggleScreenShare();
      });
      expect(connection.setScreenShareEnabled).toHaveBeenLastCalledWith(true);

      await act(async () =>
        connection.emitParticipants([{...SELF, screen: SCREEN}]),
      );
      expect(result.current.screenSharing).toBe(true);

      await act(async () => {
        await result.current.toggleScreenShare();
      });
      expect(connection.setScreenShareEnabled).toHaveBeenLastCalledWith(false);
    });

    it('si se corta desde el navegador deja de figurar compartiendo', async () => {
      const {connection, result} = await joined();
      await act(async () =>
        connection.emitParticipants([{...SELF, screen: SCREEN}]),
      );

      await act(async () => connection.emitParticipants([SELF]));

      expect(result.current.screenSharing).toBe(false);
    });

    it('silencia para mí la pantalla de otro sin silenciar a la persona', async () => {
      const {connection, result} = await joined();
      const ana = {
        username: 'ana',
        muted: false,
        screen: SCREEN,
        screenAudio: true,
      };
      await act(async () => connection.emitParticipants([SELF, ana]));

      await act(async () => result.current.toggleScreenAudioMute('ana'));
      expect(connection.setScreenAudioMuted).toHaveBeenLastCalledWith(
        'ana',
        true,
      );
      expect(result.current.participants[1]).toEqual(
        expect.objectContaining({
          username: 'ana',
          screenLocallyMuted: true,
          locallyMuted: false,
        }),
      );

      await act(async () => result.current.toggleScreenAudioMute('ana'));
      expect(connection.setScreenAudioMuted).toHaveBeenLastCalledWith(
        'ana',
        false,
      );
      expect(result.current.participants[1]?.screenLocallyMuted).toBe(false);
    });

    it('corta y vuelve a transmitir para todos el audio de la pantalla propia', async () => {
      const {connection, result} = await joined();
      const sharing = {...SELF, screen: SCREEN, screenAudio: true};
      await act(async () => connection.emitParticipants([sharing]));

      await act(async () => result.current.toggleOwnScreenAudio());
      expect(connection.setOwnScreenAudioMuted).toHaveBeenLastCalledWith(true);

      await act(async () =>
        connection.emitParticipants([{...sharing, screenAudioMuted: true}]),
      );
      await act(async () => result.current.toggleOwnScreenAudio());
      expect(connection.setOwnScreenAudioMuted).toHaveBeenLastCalledWith(false);
    });

    it('cerrar el selector no muestra ningún error', async () => {
      const {connection, result} = await joined(c =>
        c.setScreenShareEnabled.mockRejectedValueOnce(
          new ScreenShareCancelledError(),
        ),
      );

      await act(async () => {
        await result.current.toggleScreenShare();
      });

      expect(result.current.error).toBeNull();
      expect(result.current.status).toBe('connected');
      expect(connection.disconnect).not.toHaveBeenCalled();
    });

    it('si no se puede compartir avisa y sigue en la sala', async () => {
      const {result} = await joined(c =>
        c.setScreenShareEnabled.mockRejectedValueOnce(
          new Error('Permission denied by system'),
        ),
      );

      await act(async () => {
        await result.current.toggleScreenShare();
      });

      expect(result.current.error).toEqual({
        channelId: 'voice-1',
        message:
          'No se pudo compartir la pantalla. Revisá el permiso para grabar la pantalla.',
      });
      expect(result.current.status).toBe('connected');
    });
  });
});
