import {
  act,
  fireEvent,
  render,
  screen,
  within,
} from '@testing-library/react-native';
import {StyleSheet} from 'react-native';

import {
  FakeVoiceConnection,
  fakeVoiceRepository,
} from '../../voice/__tests__/fakes';
import type {VideoTrack} from 'livekit-client';

import {
  VoiceAccessDeniedError,
  type VoiceRepository,
} from '../../voice/model/VoiceModel';
import {VoiceConnectedBar} from '../../voice/view/VoiceConnectedBar';
import {VoiceProvider} from '../../voice/view/VoiceProvider';
import {useVoiceAudioSync} from '../../voice/viewmodel/useVoiceSession';
import type {Channel} from '../model/ServerModel';
import {VoiceChannelPanel} from '../view/VoiceChannelPanel';

// El VideoView real necesita el WebRTC nativo; acá alcanza con saber qué pista dibuja.
jest.mock('@livekit/react-native', () => {
  const {View} = jest.requireActual('react-native');
  return {
    VideoView: ({
      videoTrack,
      mirror,
    }: {
      videoTrack: {sid: string};
      mirror?: boolean;
    }) => (
      <View
        testID={`video-${videoTrack.sid}`}
        accessibilityLabel={mirror ? 'espejado' : undefined}
      />
    ),
  };
});

/** Pista de video falsa: el panel solo la pasa al VideoView. */
function videoTrack(sid: string) {
  return {sid} as unknown as VideoTrack;
}

const channel: Channel = {
  id: 'voice-1',
  name: 'General',
  kind: 'voice',
  index: 0,
};

const otherVoiceChannel: Channel = {
  id: 'voice-2',
  name: 'Juegos',
  kind: 'voice',
  index: 1,
};

/** Como `HomeScreen`: lleva el micrófono de la barra de usuario a la sesión. */
function AudioSync({muted}: {muted: boolean}) {
  useVoiceAudioSync(muted, false);
  return null;
}

async function renderPanel({
  repository = fakeVoiceRepository(),
  connection = new FakeVoiceConnection([{username: 'ana', muted: true}]),
  connections,
  muted = false,
  withVoice = true,
  blocked = false,
  blockedReason,
}: {
  repository?: VoiceRepository;
  connection?: FakeVoiceConnection;
  /** Una conexión por cada vez que se entra a una sala, en orden. */
  connections?: FakeVoiceConnection[];
  muted?: boolean;
  withVoice?: boolean;
  blocked?: boolean;
  blockedReason?: string;
} = {}) {
  const onToggleMute = jest.fn();
  const onOpenChannel = jest.fn();
  const queue = connections ? [...connections] : null;
  const createConnection = () => queue?.shift() ?? connection;
  type State = {muted: boolean; shown: Channel | null};
  const panel = ({muted: isMuted, shown}: State) =>
    shown ? (
      <VoiceChannelPanel
        serverId="server-1"
        serverName="Orbs"
        channel={shown}
        userName="Nico"
        userInitials="NI"
        userPhoto="https://example.com/nico.png"
        muted={isMuted}
        deafened={false}
        blocked={blocked}
        blockedReason={blockedReason}
        onToggleMute={onToggleMute}
        onToggleDeafen={jest.fn()}
      />
    ) : null;
  const tree = (state: State) =>
    withVoice ? (
      <VoiceProvider
        repository={repository}
        createConnection={createConnection}>
        <AudioSync muted={state.muted} />
        {panel(state)}
        <VoiceConnectedBar onOpenChannel={onOpenChannel} />
      </VoiceProvider>
    ) : (
      <>{panel(state)}</>
    );

  let state: State = {muted, shown: channel};
  const view = await render(tree(state));
  const update = (next: Partial<State>) => {
    state = {...state, ...next};
    return view.rerender(tree(state));
  };
  return {
    ...view,
    connection,
    repository,
    onToggleMute,
    onOpenChannel,
    setMuted: (m: boolean) => update({muted: m}),
    /** Navega a otro canal; `null` simula estar en un canal de texto u otro servidor. */
    show: (shown: Channel | null) => update({shown}),
  };
}

describe('VoiceChannelPanel', () => {
  it('entra a la sala al confirmar y muestra a los participantes conectados', async () => {
    const {connection, repository, onToggleMute} = await renderPanel();

    expect(screen.queryByTestId('voice-room')).toBeNull();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );

    expect(repository.join).toHaveBeenCalledWith('server-1', 'voice-1');
    expect(connection.connect).toHaveBeenCalledWith(
      {url: 'wss://livekit.test', token: 'token'},
      {muted: false, deafened: false},
    );
    expect(screen.getByText('Estás en General')).toBeOnTheScreen();
    expect(screen.getByText('PARTICIPANTES — 2')).toBeOnTheScreen();
    expect(screen.getByText('Nico')).toBeOnTheScreen();
    expect(screen.getByText('ana')).toBeOnTheScreen();
    expect(screen.getByText('Micrófono silenciado')).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Silenciar micrófono'}),
    );
    expect(onToggleMute).toHaveBeenCalledTimes(1);
  });

  it('transmite a la sala el silenciado del micrófono', async () => {
    const {connection, setMuted} = await renderPanel();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );

    await setMuted(true);

    expect(connection.setMuted).toHaveBeenLastCalledWith(true);
  });

  it('al salir se desconecta y vuelve a ofrecer entrar', async () => {
    const {connection} = await renderPanel();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Salir del canal de voz'}),
    );

    expect(connection.disconnect).toHaveBeenCalled();
    expect(screen.queryByTestId('voice-room')).toBeNull();
    expect(
      screen.getByRole('button', {name: 'Entrar a General'}),
    ).toBeOnTheScreen();
  });

  describe('sesión que sigue al navegar', () => {
    it('al ir a otro canal o servidor sigue conectado y lo indica en la barra', async () => {
      const {connection, show} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await show(null);

      expect(connection.disconnect).not.toHaveBeenCalled();
      expect(screen.getByText('Voz conectada')).toBeOnTheScreen();
      expect(screen.getByText('General / Orbs')).toBeOnTheScreen();
    });

    it('al volver al canal muestra la sala sin reconectar', async () => {
      const {connection, repository, show} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await show(null);

      await show(channel);

      expect(screen.getByTestId('voice-room')).toBeOnTheScreen();
      expect(repository.join).toHaveBeenCalledTimes(1);
      expect(connection.connect).toHaveBeenCalledTimes(1);
    });

    it('el silenciado llega a la sala aunque no se esté viendo el canal', async () => {
      const {connection, show, setMuted} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await show(null);

      await setMuted(true);

      expect(connection.setMuted).toHaveBeenLastCalledWith(true);
    });

    it('la barra vuelve al canal conectado y cuelga', async () => {
      const {connection, show, onOpenChannel} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await show(null);

      await fireEvent.press(
        screen.getByRole('button', {name: 'Volver al canal de voz General'}),
      );
      expect(onOpenChannel).toHaveBeenCalledWith('server-1', 'voice-1');

      await fireEvent.press(
        screen.getByRole('button', {name: 'Desconectarse de la voz'}),
      );
      expect(connection.disconnect).toHaveBeenCalled();
      expect(screen.queryByTestId('voice-connected-bar')).toBeNull();
    });

    it('en otro canal de voz ofrece entrar y al hacerlo sale del anterior', async () => {
      const first = new FakeVoiceConnection();
      const second = new FakeVoiceConnection();
      const {repository, show} = await renderPanel({
        connections: [first, second],
      });
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await show(otherVoiceChannel);

      expect(first.disconnect).not.toHaveBeenCalled();
      expect(screen.queryByTestId('voice-room')).toBeNull();
      expect(
        screen.getByText(
          'Estás conectado a General. Al entrar acá salís de ese canal.',
        ),
      ).toBeOnTheScreen();

      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a Juegos'}),
      );

      expect(first.disconnect).toHaveBeenCalled();
      expect(repository.join).toHaveBeenLastCalledWith('server-1', 'voice-2');
      expect(screen.getByText('Estás en Juegos')).toBeOnTheScreen();
      expect(screen.getByText('Juegos / Orbs')).toBeOnTheScreen();
    });

    it('al cerrar la pantalla de inicio (desmontar el provider) sale de la sala', async () => {
      const {connection, unmount} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await unmount();

      expect(connection.disconnect).toHaveBeenCalled();
    });
  });

  describe('recuadros', () => {
    const others = [
      {username: 'ana', muted: false},
      {username: 'beto', muted: false},
    ];

    async function joinWithThree() {
      const view = await renderPanel({
        connection: new FakeVoiceConnection(others),
      });
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      return view;
    }

    /** Simula que el layout midió la grilla, como pasa en web y mobile. */
    async function measureGrid(width: number) {
      await fireEvent(screen.getByTestId('voice-participant-grid'), 'layout', {
        nativeEvent: {layout: {width, height: 400}},
      });
    }

    it('con cantidad impar todos los recuadros miden lo mismo', async () => {
      await joinWithThree();
      // 700px entran 3 columnas de 220 (más los gaps): una sola fila de 3.
      await measureGrid(700);

      const widths = screen
        .getAllByTestId('voice-participant-tile')
        .map(tile => StyleSheet.flatten(tile.props.style).width);
      expect(new Set(widths).size).toBe(1);
      expect(widths[0]).toBeGreaterThan(0);
    });

    it('cuando no entran en una fila, la última no se estira', async () => {
      await joinWithThree();
      // 480px entran 2 columnas: 2 + 1, y el último mide igual que los otros.
      await measureGrid(480);

      const widths = screen
        .getAllByTestId('voice-participant-tile')
        .map(tile => StyleSheet.flatten(tile.props.style).width);
      expect(widths).toEqual([widths[0], widths[0], widths[0]]);
    });

    it('al tocar un recuadro lo fija arriba y los demás pasan a la tira', async () => {
      await joinWithThree();

      await fireEvent.press(screen.getByRole('button', {name: 'Fijar a beto'}));

      const tiles = screen.getAllByTestId('voice-participant-tile');
      const [pinnedTile] = tiles;
      expect(
        pinnedTile &&
          within(pinnedTile).queryByRole('button', {
            name: 'Dejar de fijar a beto',
          }),
      ).toBeOnTheScreen();
      expect(screen.getByTestId('voice-participant-strip')).toBeOnTheScreen();
      expect(tiles).toHaveLength(3);
    });

    it('ofrece un botón explícito para desanclar y volver a la grilla', async () => {
      await joinWithThree();
      await fireEvent.press(screen.getByRole('button', {name: 'Fijar a beto'}));

      await fireEvent.press(screen.getByRole('button', {name: 'Desanclar'}));

      expect(screen.queryByTestId('voice-participant-strip')).toBeNull();
      expect(screen.getByTestId('voice-participant-grid')).toBeOnTheScreen();
    });

    it('tocar otro cambia el fijado y tocar el fijado vuelve a la grilla', async () => {
      await joinWithThree();
      await fireEvent.press(screen.getByRole('button', {name: 'Fijar a beto'}));

      await fireEvent.press(screen.getByRole('button', {name: 'Fijar a ana'}));
      const [pinnedTile] = screen.getAllByTestId('voice-participant-tile');
      expect(
        pinnedTile &&
          within(pinnedTile).queryByRole('button', {
            name: 'Dejar de fijar a ana',
          }),
      ).toBeOnTheScreen();

      await fireEvent.press(
        screen.getByRole('button', {name: 'Dejar de fijar a ana'}),
      );
      expect(screen.queryByTestId('voice-participant-strip')).toBeNull();
    });

    it('si el fijado se va de la sala vuelve la grilla', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await fireEvent.press(screen.getByRole('button', {name: 'Fijar a ana'}));

      await act(async () =>
        connection.emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
        ]),
      );

      expect(screen.queryByTestId('voice-participant-strip')).toBeNull();
      expect(screen.getAllByTestId('voice-participant-tile')).toHaveLength(1);
    });

    it('mantiene los controles fuera del scroll de participantes en viewports bajos', async () => {
      await joinWithThree();

      expect(screen.getByTestId('voice-participants-scroll')).toBeOnTheScreen();
      expect(screen.getByTestId('voice-controls')).toBeOnTheScreen();
      expect(
        within(screen.getByTestId('voice-participants-scroll')).queryByTestId(
          'voice-controls',
        ),
      ).toBeNull();
    });
  });

  describe('audio individual', () => {
    it('silencia y vuelve a escuchar a otro participante solo para el usuario local', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      const pin = screen.getByRole('button', {name: 'Fijar a ana'});
      const mute = screen.getByRole('button', {
        name: 'Silenciar a ana para mí',
      });
      expect(
        within(pin).queryByRole('button', {name: 'Silenciar a ana para mí'}),
      ).toBeNull();

      await fireEvent.press(mute);

      expect(connection.setParticipantMuted).toHaveBeenLastCalledWith(
        'ana',
        true,
      );
      expect(screen.getByText('Silenciado para vos')).toBeOnTheScreen();
      expect(
        screen.getByRole('button', {name: 'Volver a escuchar a ana'}),
      ).toBeOnTheScreen();
      expect(screen.queryByTestId('voice-participant-strip')).toBeNull();

      await fireEvent.press(
        screen.getByRole('button', {name: 'Volver a escuchar a ana'}),
      );

      expect(connection.setParticipantMuted).toHaveBeenLastCalledWith(
        'ana',
        false,
      );
      expect(screen.queryByText('Silenciado para vos')).toBeNull();
    });

    it('no ofrece silenciar individualmente al participante local', async () => {
      await renderPanel({connection: new FakeVoiceConnection()});
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      expect(
        screen.queryByRole('button', {name: 'Silenciar a Nico para mí'}),
      ).toBeNull();
    });
  });

  it('si la sala se cae vuelve al estado inicial', async () => {
    const {connection} = await renderPanel();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );

    await act(async () => connection.dropConnection());

    expect(screen.queryByTestId('voice-room')).toBeNull();
  });

  it('sin permiso para el canal muestra el motivo y no se conecta', async () => {
    const repository = fakeVoiceRepository({
      join: jest.fn().mockRejectedValue(new VoiceAccessDeniedError()),
    });
    const {connection} = await renderPanel({repository});

    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );

    expect(connection.connect).not.toHaveBeenCalled();
    expect(
      screen.getByText('No tenés permiso para entrar a este canal de voz.'),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('voice-room')).toBeNull();
  });

  it('sin VoiceProvider avisa que el audio no está disponible', async () => {
    await renderPanel({withVoice: false});

    expect(
      screen.getByText('La conexión de audio todavía no está disponible.'),
    ).toBeOnTheScreen();
  });

  it('sin connect deshabilita entrar y muestra el motivo', async () => {
    const {repository} = await renderPanel({
      blocked: true,
      blockedReason: 'No podés conectarte a la voz en este servidor',
    });

    expect(
      screen.getByRole('button', {name: 'Entrar a General'}),
    ).toBeDisabled();
    expect(
      screen.getByText('No podés conectarte a la voz en este servidor'),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('voice-room')).toBeNull();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Entrar a General'}),
    );
    expect(repository.join).not.toHaveBeenCalled();
  });

  it('sin bloqueo el motivo no aparece y el botón queda habilitado', async () => {
    await renderPanel();

    expect(
      screen.getByRole('button', {name: 'Entrar a General'}),
    ).toBeEnabled();
    expect(screen.queryByTestId('voice-blocked-reason')).toBeNull();
  });

  describe('video', () => {
    it('sin cámara cada participante sigue con el recuadro del avatar', async () => {
      await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      expect(screen.getAllByTestId('voice-participant-avatar')).toHaveLength(2);
      expect(screen.queryByTestId(/^video-/)).toBeNull();
    });

    it('prende y apaga la cámara propia', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await fireEvent.press(
        screen.getByRole('button', {name: 'Prender cámara'}),
      );
      expect(connection.setCameraEnabled).toHaveBeenLastCalledWith(true);

      await fireEvent.press(
        screen.getByRole('button', {name: 'Apagar cámara'}),
      );
      expect(connection.setCameraEnabled).toHaveBeenLastCalledWith(false);
      expect(
        screen.getByRole('button', {name: 'Prender cámara'}),
      ).toBeOnTheScreen();
    });

    it('con cámara, el feed reemplaza al avatar en el recuadro de ese participante', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await act(async () =>
        connection.emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
          {username: 'ana', muted: true, video: videoTrack('ana-cam')},
        ]),
      );

      expect(screen.getByTestId('video-ana-cam')).toBeOnTheScreen();
      expect(screen.getAllByTestId('voice-participant-avatar')).toHaveLength(1);
      expect(screen.getByText('ana')).toBeOnTheScreen();
      expect(screen.getAllByTestId('voice-participant-tile')).toHaveLength(2);
    });

    it('el video propio se ve espejado, como un espejo', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await act(async () =>
        connection.emitParticipants([
          {
            username: 'nico',
            muted: false,
            isLocal: true,
            video: videoTrack('nico-cam'),
          },
        ]),
      );

      expect(screen.getByTestId('video-nico-cam')).toHaveProp(
        'accessibilityLabel',
        'espejado',
      );
    });

    it('al apagarse la cámara de alguien vuelve su avatar', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await act(async () =>
        connection.emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
          {username: 'ana', muted: false, video: videoTrack('ana-cam')},
        ]),
      );

      await act(async () =>
        connection.emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
          {username: 'ana', muted: false},
        ]),
      );

      expect(screen.queryByTestId('video-ana-cam')).toBeNull();
      expect(screen.getAllByTestId('voice-participant-avatar')).toHaveLength(2);
    });

    it('si se niega el permiso de cámara avisa y sigue en la sala con audio', async () => {
      const connection = new FakeVoiceConnection();
      connection.setCameraEnabled.mockRejectedValueOnce(
        new Error('NotAllowedError'),
      );
      await renderPanel({connection});
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await fireEvent.press(
        screen.getByRole('button', {name: 'Prender cámara'}),
      );

      expect(
        screen.getByText(
          'No se pudo prender la cámara. Revisá el permiso de la cámara.',
        ),
      ).toBeOnTheScreen();
      expect(screen.getByTestId('voice-room')).toBeOnTheScreen();
      expect(
        screen.getByRole('button', {name: 'Prender cámara'}),
      ).toBeOnTheScreen();
      expect(connection.disconnect).not.toHaveBeenCalled();
    });

    it('al salir y volver a entrar la cámara arranca apagada', async () => {
      await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await fireEvent.press(
        screen.getByRole('button', {name: 'Prender cámara'}),
      );

      await fireEvent.press(
        screen.getByRole('button', {name: 'Salir del canal de voz'}),
      );
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      expect(
        screen.getByRole('button', {name: 'Prender cámara'}),
      ).toBeOnTheScreen();
    });
  });

  describe('compartir pantalla', () => {
    const self = {username: 'nico', muted: false, isLocal: true};
    const ana = {username: 'ana', muted: false};

    it('comparte la pantalla desde los controles de la sala', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await fireEvent.press(
        screen.getByRole('button', {name: 'Compartir pantalla'}),
      );
      expect(connection.setScreenShareEnabled).toHaveBeenCalledWith(true);

      await act(async () =>
        connection.emitParticipants([
          {...self, screen: videoTrack('nico-screen')},
          ana,
        ]),
      );
      await fireEvent.press(
        screen.getByRole('button', {name: 'Dejar de compartir pantalla'}),
      );
      expect(connection.setScreenShareEnabled).toHaveBeenLastCalledWith(false);
    });

    it('no ofrece compartir si el dispositivo no puede', async () => {
      const connection = new FakeVoiceConnection([ana]);
      connection.canShareScreen.mockReturnValue(false);
      await renderPanel({connection});
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      expect(
        screen.queryByRole('button', {name: 'Compartir pantalla'}),
      ).toBeNull();
    });

    it('cuando otro empieza a compartir, su pantalla se fija sola arriba', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await act(async () =>
        connection.emitParticipants([
          self,
          {...ana, screen: videoTrack('ana-screen')},
        ]),
      );

      const pinned = screen.getByRole('button', {
        name: 'Dejar de fijar la pantalla de ana',
      });
      expect(within(pinned).getByTestId('video-ana-screen')).toBeOnTheScreen();
      expect(within(pinned).getByText('Pantalla de ana')).toBeOnTheScreen();
      // La persona sigue con su propio recuadro en la tira.
      const strip = screen.getByTestId('voice-participant-strip');
      expect(
        within(strip).getByRole('button', {name: 'Fijar a ana'}),
      ).toBeOnTheScreen();
    });

    it('al dejar de compartir vuelve la grilla', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await act(async () =>
        connection.emitParticipants([
          self,
          {...ana, screen: videoTrack('ana-screen')},
        ]),
      );

      await act(async () => connection.emitParticipants([self, ana]));

      expect(screen.queryByTestId('voice-screen-tile')).toBeNull();
      expect(screen.getByTestId('voice-participant-grid')).toBeOnTheScreen();
    });

    it('si la pantalla trae audio se puede silenciar aparte de la persona', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await act(async () =>
        connection.emitParticipants([
          self,
          {...ana, screen: videoTrack('ana-screen'), screenAudio: true},
        ]),
      );

      await fireEvent.press(
        screen.getByRole('button', {
          name: 'Silenciar la pantalla de ana para mí',
        }),
      );

      expect(connection.setScreenAudioMuted).toHaveBeenCalledWith('ana', true);
      expect(connection.setParticipantMuted).not.toHaveBeenCalled();
      expect(
        screen.getByRole('button', {
          name: 'Volver a escuchar la pantalla de ana',
        }),
      ).toBeOnTheScreen();
      // Tocar el botón de audio no cambia qué está fijado.
      expect(
        screen.getByRole('button', {name: 'Dejar de fijar la pantalla de ana'}),
      ).toBeOnTheScreen();
    });

    it('sin audio en la pantalla no ofrece silenciarla', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );
      await act(async () =>
        connection.emitParticipants([
          self,
          {...ana, screen: videoTrack('ana-screen')},
        ]),
      );

      expect(
        screen.queryByRole('button', {name: /Silenciar la pantalla/}),
      ).toBeNull();
    });

    it('la pantalla propia aparece en la grilla pero no se fija sola', async () => {
      const {connection} = await renderPanel();
      await fireEvent.press(
        screen.getByRole('button', {name: 'Entrar a General'}),
      );

      await act(async () =>
        connection.emitParticipants([
          {...self, screen: videoTrack('nico-screen')},
          ana,
        ]),
      );

      expect(screen.getByTestId('voice-participant-grid')).toBeOnTheScreen();
      expect(
        screen.getByRole('button', {name: 'Fijar la pantalla de Nico'}),
      ).toBeOnTheScreen();
    });
  });
});
