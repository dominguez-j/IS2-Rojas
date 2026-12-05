import {fireEvent, render, screen} from '@testing-library/react-native';

import {VoiceConnectedBar} from '../view/VoiceConnectedBar';
import {
  PrivateCallsContext,
  type PrivateCallsState,
} from '../viewmodel/usePrivateCalls';
import {
  VoiceSessionContext,
  type VoiceRoomTarget,
  type VoiceSession,
} from '../viewmodel/useVoiceSession';
import {fakePrivateCallsState, fakeVoiceSession} from './fakes';

const dmRoom: VoiceRoomTarget = {
  serverId: '',
  channelId: 'dm:dm-1',
  channelName: 'Ana',
  call: {callId: 'call-1', conversationId: 'dm-1', peerUsername: 'ana'},
};

const channelRoom: VoiceRoomTarget = {
  serverId: 'server-1',
  serverName: 'Orbs',
  channelId: 'voice-1',
  channelName: 'General',
};

async function renderBar({
  session = {},
  calls = {},
  conversationOpenable = true,
}: {
  session?: Partial<VoiceSession>;
  calls?: Partial<PrivateCallsState>;
  /** Sin navegación a conversaciones (p. ej. desde un servidor): la franja de la llamada no responde. */
  conversationOpenable?: boolean;
}) {
  const onOpenChannel = jest.fn();
  const onOpenConversation = conversationOpenable ? jest.fn() : undefined;
  const sessionState = fakeVoiceSession(session);
  const callsState = fakePrivateCallsState(calls);
  await render(
    <VoiceSessionContext.Provider value={sessionState}>
      <PrivateCallsContext.Provider value={callsState}>
        <VoiceConnectedBar
          onOpenChannel={onOpenChannel}
          onOpenConversation={onOpenConversation}
        />
      </PrivateCallsContext.Provider>
    </VoiceSessionContext.Provider>,
  );
  return {sessionState, onOpenChannel, onOpenConversation};
}

describe('VoiceConnectedBar', () => {
  it('muestra la llamada conectada con el nombre del otro y vuelve a su conversación', async () => {
    const {onOpenChannel, onOpenConversation} = await renderBar({
      session: {status: 'connected', room: dmRoom},
      calls: {phase: 'active'},
    });

    expect(screen.getByText('Llamada conectada')).toBeOnTheScreen();
    expect(screen.getByText('Ana')).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a la llamada con Ana'}),
    );

    expect(onOpenConversation).toHaveBeenCalledWith('dm-1');
    expect(onOpenChannel).not.toHaveBeenCalled();
  });

  it('mientras suena la llamada saliente muestra Llamando…', async () => {
    await renderBar({
      session: {status: 'connected', room: dmRoom},
      calls: {phase: 'outgoing'},
    });

    expect(screen.getByText('Llamando…')).toBeOnTheScreen();
    expect(screen.queryByText('Llamada conectada')).toBeNull();
  });

  it('mientras conecta la llamada muestra Conectando…', async () => {
    await renderBar({
      session: {status: 'connecting', room: dmRoom},
      calls: {phase: 'active'},
    });

    expect(screen.getByText('Conectando…')).toBeOnTheScreen();
  });

  it('sin navegación a la conversación la franja de una llamada queda deshabilitada', async () => {
    await renderBar({
      session: {status: 'connected', room: dmRoom},
      calls: {phase: 'active'},
      conversationOpenable: false,
    });

    expect(
      screen.getByRole('button', {name: 'Volver a la llamada con Ana'}),
    ).toBeDisabled();
  });

  it('colgar desde la franja cuelga la llamada', async () => {
    const {sessionState} = await renderBar({
      session: {status: 'connected', room: dmRoom},
      calls: {phase: 'active'},
    });

    await fireEvent.press(screen.getByRole('button', {name: 'Colgar llamada'}));

    expect(sessionState.leave).toHaveBeenCalledTimes(1);
  });

  it('en un canal de voz sigue volviendo al canal', async () => {
    const {onOpenChannel, onOpenConversation} = await renderBar({
      session: {status: 'connected', room: channelRoom},
    });

    expect(screen.getByText('Voz conectada')).toBeOnTheScreen();
    expect(screen.getByText('General / Orbs')).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver al canal de voz General'}),
    );

    expect(onOpenChannel).toHaveBeenCalledWith('server-1', 'voice-1');
    expect(onOpenConversation).not.toHaveBeenCalled();
  });
});
