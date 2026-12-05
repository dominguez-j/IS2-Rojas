import {fireEvent, render, screen, within} from '@testing-library/react-native';
import {Dimensions, StyleSheet} from 'react-native';
import type {VideoTrack} from 'livekit-client';

import type {VoiceParticipant} from '../model/VoiceModel';
import {PrivateCallPanel} from '../view/PrivateCallPanel';
import {
  PrivateCallsContext,
  type PrivateCallsState,
} from '../viewmodel/usePrivateCalls';
import {
  VoiceSessionContext,
  type VoiceSession,
} from '../viewmodel/useVoiceSession';
import {
  fakePrivateCall,
  fakePrivateCallsState,
  fakeVoiceSession,
} from './fakes';

// El VideoView real necesita el WebRTC nativo; acá alcanza con saber qué pista dibuja.
jest.mock('@livekit/react-native', () => {
  const {View} = jest.requireActual('react-native');
  return {
    VideoView: ({videoTrack}: {videoTrack: {sid: string}}) => (
      <View testID={`video-${videoTrack.sid}`} />
    ),
  };
});

const mockLockAsync = jest.fn((_lock: string) => Promise.resolve());
jest.mock('expo-screen-orientation', () => ({
  OrientationLock: {LANDSCAPE: 'LANDSCAPE', PORTRAIT_UP: 'PORTRAIT_UP'},
  lockAsync: (lock: string) => mockLockAsync(lock),
}));

function videoTrack(sid: string) {
  return {sid} as unknown as VideoTrack;
}

const peer = {name: 'Ana', initials: 'AN', color: '#123456'};
const local = {name: 'Nico', initials: 'NI'};

const dmRoom = {
  serverId: '',
  channelId: 'dm:dm-1',
  channelName: 'Ana',
  call: {callId: 'call-1', conversationId: 'dm-1', peerUsername: 'ana'},
};

const remote: VoiceParticipant = {username: 'ana', muted: true, speaking: true};
const self: VoiceParticipant = {username: 'nico', muted: false, isLocal: true};

type AudioProps = {
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
};

async function renderPanel({
  calls = {},
  session = {},
  audio = {},
}: {
  calls?: Partial<PrivateCallsState>;
  session?: Partial<VoiceSession>;
  audio?: Partial<AudioProps>;
} = {}) {
  const callsState = fakePrivateCallsState(calls);
  const sessionState = fakeVoiceSession(session);
  const audioState: AudioProps = {
    muted: false,
    deafened: false,
    onToggleMute: jest.fn(),
    onToggleDeafen: jest.fn(),
    ...audio,
  };
  await render(
    <VoiceSessionContext.Provider value={sessionState}>
      <PrivateCallsContext.Provider value={callsState}>
        <PrivateCallPanel
          conversationId="dm-1"
          peer={peer}
          local={local}
          {...audioState}
        />
      </PrivateCallsContext.Provider>
    </VoiceSessionContext.Provider>,
  );
  return {callsState, sessionState, audioState};
}

describe('PrivateCallPanel', () => {
  it('no muestra nada sin llamada ni aviso de esta conversación', async () => {
    await renderPanel({
      calls: {
        current: fakePrivateCall({conversationId: 'otra'}),
        phase: 'outgoing',
      },
    });

    expect(screen.queryByTestId('private-call-panel')).toBeNull();
  });

  it('mientras suena muestra a quien llama y cancela la llamada', async () => {
    const {callsState} = await renderPanel({
      calls: {phase: 'outgoing', current: fakePrivateCall()},
    });

    expect(screen.getByText('Llamando a Ana…')).toBeOnTheScreen();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Cancelar llamada'}),
    );

    expect(callsState.hangUp).toHaveBeenCalledTimes(1);
  });

  it('mientras suena una videollamada lo dice', async () => {
    await renderPanel({
      calls: {phase: 'outgoing', current: fakePrivateCall({video: true})},
    });

    expect(screen.getByText('Videollamando a Ana…')).toBeOnTheScreen();
    expect(screen.queryByText('Llamando a Ana…')).toBeNull();
  });

  it('mientras suena permite silenciar el micrófono y ensordecer', async () => {
    const {audioState} = await renderPanel({
      calls: {phase: 'outgoing', current: fakePrivateCall()},
    });

    await fireEvent.press(
      screen.getByRole('button', {name: 'Silenciar micrófono'}),
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Ensordecer'}));

    expect(audioState.onToggleMute).toHaveBeenCalledTimes(1);
    expect(audioState.onToggleDeafen).toHaveBeenCalledTimes(1);
  });

  it('en la llamada activa muestra los recuadros de cada participante y los controles', async () => {
    const {callsState, sessionState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self, remote],
      },
    });

    expect(screen.getAllByTestId('voice-participant-tile')).toHaveLength(2);
    expect(screen.getByText('Nico')).toBeOnTheScreen();
    expect(screen.getByText('Ana')).toBeOnTheScreen();
    expect(screen.queryByText('Llamando a Ana…')).toBeNull();

    await fireEvent.press(screen.getByRole('button', {name: 'Prender cámara'}));
    expect(sessionState.toggleCamera).toHaveBeenCalledTimes(1);

    await fireEvent.press(screen.getByRole('button', {name: 'Colgar'}));
    expect(callsState.hangUp).toHaveBeenCalledTimes(1);
  });

  it('con zoom alto acota los recuadros y deja colgar y silenciar siempre visibles', async () => {
    // El zoom del navegador achica la ventana en píxeles CSS: antes los recuadros se apilaban y
    // empujaban los controles fuera de la pantalla.
    const original = Dimensions.get('window');
    Dimensions.set({window: {...original, width: 360, height: 320}});
    try {
      await renderPanel({
        calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
        session: {
          status: 'connected',
          room: dmRoom,
          participants: [self, remote],
        },
      });

      const scroll = screen.getByTestId('private-call-tiles-scroll');
      // CustomScroll aplica el estilo (y el alto máximo) al contenedor del ScrollView.
      expect(StyleSheet.flatten(scroll.parent?.props.style).maxHeight).toBe(
        128,
      );
      // Sin `flex: 1`: en Android el ScrollView quedaba en alto 0 dentro de un
      // contenedor que solo tiene alto máximo y aplastaba los recuadros.
      expect(StyleSheet.flatten(scroll.props.style)).toEqual({
        flexGrow: 0,
        flexShrink: 1,
      });
      expect(
        within(scroll).getAllByTestId('voice-participant-tile'),
      ).toHaveLength(2);
      expect(within(scroll).queryByRole('button', {name: 'Colgar'})).toBeNull();
      const controls = screen.getByTestId('private-call-controls');
      expect(StyleSheet.flatten(controls.props.style).flexShrink).toBe(0);
      expect(
        within(controls).getByRole('button', {name: 'Colgar'}),
      ).toBeOnTheScreen();
      expect(
        within(controls).getByRole('button', {name: 'Silenciar micrófono'}),
      ).toBeOnTheScreen();
    } finally {
      Dimensions.set({window: original});
    }
  });

  it('muestra la cámara del participante que la transmite y ofrece apagarla si está prendida', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        cameraOn: true,
        participants: [self, {...remote, video: videoTrack('v-ana')}],
      },
    });

    expect(screen.getByTestId('video-v-ana')).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Apagar cámara'}),
    ).toBeOnTheScreen();
  });

  it('en la llamada activa pone micrófono, ensordecer, cámara y colgar en ese orden', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {status: 'connected', room: dmRoom, participants: [self]},
    });

    // Los recuadros también son botones (fijar); el orden que importa es el de los controles.
    const labels = within(screen.getByTestId('private-call-controls'))
      .getAllByRole('button')
      .map(button => button.props.accessibilityLabel);
    expect(labels).toEqual([
      'Silenciar micrófono',
      'Ensordecer',
      'Prender cámara',
      'Colgar',
    ]);
  });

  it('con compartir pantalla disponible lo ofrece antes de colgar', async () => {
    const {sessionState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self],
        screenShareAvailable: true,
      },
    });

    // Los recuadros también son botones (fijar); el orden que importa es el de los controles.
    const labels = within(screen.getByTestId('private-call-controls'))
      .getAllByRole('button')
      .map(button => button.props.accessibilityLabel);
    expect(labels).toEqual([
      'Silenciar micrófono',
      'Ensordecer',
      'Prender cámara',
      'Compartir pantalla',
      'Colgar',
    ]);
    await fireEvent.press(
      screen.getByRole('button', {name: 'Compartir pantalla'}),
    );
    expect(sessionState.toggleScreenShare).toHaveBeenCalledTimes(1);
  });

  it('los recuadros de la grilla tienen alto propio en 16:9', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self, remote],
      },
    });

    for (const tile of screen.getAllByTestId('voice-participant-tile')) {
      const {width, height} = StyleSheet.flatten(tile.props.style);
      expect(height).toBe(Math.round((Number(width) * 9) / 16));
      expect(height).toBeGreaterThan(0);
    }
  });

  it('fija sola la pantalla del otro en el escenario, con las personas debajo', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self, {...remote, screen: videoTrack('s-ana')}],
      },
    });

    const tiles = within(
      screen.getByTestId('private-call-tiles'),
    ).getAllByTestId(/^voice-(screen|participant)-tile$/);
    const [first] = tiles;
    if (!first) throw new Error('No hay recuadros.');
    expect(first).toHaveProp('testID', 'voice-screen-tile');
    expect(screen.getByTestId('voice-stage')).toBeOnTheScreen();
    expect(screen.getByTestId('voice-participant-strip')).toBeOnTheScreen();
    expect(within(first).getByTestId('video-s-ana')).toBeOnTheScreen();
    expect(within(first).getByText('Pantalla de Ana')).toBeOnTheScreen();
    expect(tiles).toHaveLength(3);
  });

  it('pone la pantalla fijada a pantalla completa en horizontal y al salir la desancla', async () => {
    mockLockAsync.mockClear();
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self, {...remote, screen: videoTrack('s-ana')}],
      },
    });

    await fireEvent.press(
      screen.getByRole('button', {name: 'Ver en pantalla completa'}),
    );

    const fullscreen = screen.getByTestId('voice-screen-fullscreen');
    expect(within(fullscreen).getByTestId('video-s-ana')).toBeOnTheScreen();
    expect(mockLockAsync).toHaveBeenLastCalledWith('LANDSCAPE');

    await fireEvent.press(
      screen.getByRole('button', {name: 'Salir de pantalla completa de Ana'}),
    );

    expect(screen.queryByTestId('voice-screen-fullscreen')).toBeNull();
    expect(mockLockAsync).toHaveBeenLastCalledWith('PORTRAIT_UP');
    expect(screen.queryByTestId('voice-stage')).toBeNull();
  });

  it('una cámara fijada no ofrece pantalla completa', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self, {...remote, video: videoTrack('v-ana')}],
      },
    });

    await fireEvent.press(
      screen.getAllByRole('button', {name: /^Fijar .*Ana/})[0]!,
    );

    expect(screen.getByTestId('voice-stage')).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Ver en pantalla completa'}),
    ).toBeNull();
  });

  it('permite dejar de escuchar el audio de la pantalla del otro', async () => {
    const {sessionState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [
          self,
          {...remote, screen: videoTrack('s-ana'), screenAudio: true},
        ],
      },
    });

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Silenciar la pantalla de Ana para mí',
      }),
    );

    expect(sessionState.toggleScreenAudioMute).toHaveBeenCalledWith('ana');
  });

  it('quien comparte con audio puede cortarlo para todos sin dejar de compartir', async () => {
    const {sessionState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [
          {...self, screen: videoTrack('s-nico'), screenAudio: true},
          remote,
        ],
      },
    });

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Cortar el audio de tu pantalla para todos',
      }),
    );

    expect(sessionState.toggleOwnScreenAudio).toHaveBeenCalledTimes(1);
  });

  it('con micrófono silenciado lo muestra apagado y el botón lo vuelve a activar', async () => {
    const {audioState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {status: 'connected', room: dmRoom, participants: [self]},
      audio: {muted: true},
    });

    expect(
      screen.getByRole('button', {name: 'Activar micrófono'}).props
        .accessibilityState,
    ).toEqual(expect.objectContaining({selected: true}));
    await fireEvent.press(
      screen.getByRole('button', {name: 'Activar micrófono'}),
    );

    expect(audioState.onToggleMute).toHaveBeenCalledTimes(1);
  });

  it('ensordecido muestra el botón para dejar de ensordecer y deshabilita el micrófono', async () => {
    const {audioState} = await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {status: 'connected', room: dmRoom, participants: [self]},
      audio: {deafened: true},
    });

    expect(
      screen.getByRole('button', {name: 'Dejar de ensordecer'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Silenciar micrófono'}),
    ).toBeDisabled();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Silenciar micrófono'}),
    );

    expect(audioState.onToggleMute).not.toHaveBeenCalled();
  });

  it('mientras conecta muestra Conectando… en lugar de los recuadros', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {status: 'connecting', room: dmRoom, participants: [self]},
    });

    expect(screen.getByText('Conectando…')).toBeOnTheScreen();
    expect(screen.queryByTestId('private-call-tiles')).toBeNull();
  });

  it('muestra el error de la sala solo si es de esta llamada', async () => {
    await renderPanel({
      calls: {phase: 'active', current: fakePrivateCall({status: 'ACTIVE'})},
      session: {
        status: 'connected',
        room: dmRoom,
        participants: [self],
        error: {channelId: 'dm:dm-1', message: 'No se pudo prender la cámara.'},
      },
    });

    expect(screen.getByText('No se pudo prender la cámara.')).toBeOnTheScreen();
  });

  it('no repite el error de conexión que ya llega como aviso', async () => {
    await renderPanel({
      calls: {
        notice: {
          conversationId: 'dm-1',
          message: 'No se pudo conectar a la llamada.',
        },
      },
      session: {
        status: 'idle',
        error: {
          channelId: 'dm:dm-1',
          message: 'No se pudo conectar a la llamada.',
        },
      },
    });

    expect(
      screen.getAllByText('No se pudo conectar a la llamada.'),
    ).toHaveLength(1);
  });

  it('muestra el aviso de la llamada terminada y permite cerrarlo', async () => {
    const {callsState} = await renderPanel({
      calls: {
        notice: {conversationId: 'dm-1', message: 'Ana rechazó la llamada.'},
      },
    });

    expect(screen.getByText('Ana rechazó la llamada.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', {name: 'Cerrar aviso'}));

    expect(callsState.dismissNotice).toHaveBeenCalledTimes(1);
  });

  it('no muestra el aviso de otra conversación', async () => {
    await renderPanel({
      calls: {
        notice: {
          conversationId: 'otra',
          message: 'Otra persona rechazó la llamada.',
        },
      },
    });

    expect(screen.queryByText('Otra persona rechazó la llamada.')).toBeNull();
    expect(screen.queryByTestId('private-call-panel')).toBeNull();
  });
});
