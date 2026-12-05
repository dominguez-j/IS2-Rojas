import {useMemo, type ReactNode} from 'react';

import type {
  CallSignals,
  ParticipantSignals,
  VoiceConnection,
  VoiceRepository,
} from '../model/VoiceModel';
import {VoiceContext} from '../viewmodel/VoiceContext';
import {
  PrivateCallsContext,
  usePrivateCallsState,
} from '../viewmodel/usePrivateCalls';
import {
  VoiceSessionContext,
  useVoiceSessionState,
} from '../viewmodel/useVoiceSession';
import {IncomingCallModal} from './IncomingCallModal';

export function VoiceProvider({
  repository,
  createConnection,
  callSignals,
  participantSignals,
  children,
}: {
  repository: VoiceRepository;
  createConnection: () => VoiceConnection;
  callSignals?: CallSignals;
  participantSignals?: ParticipantSignals;
  children: ReactNode;
}) {
  const value = useMemo(
    () => ({repository, createConnection, callSignals, participantSignals}),
    [repository, createConnection, callSignals, participantSignals],
  );
  const session = useVoiceSessionState(value);
  const privateCalls = usePrivateCallsState(value, session);

  return (
    <VoiceContext.Provider value={value}>
      <VoiceSessionContext.Provider value={session}>
        <PrivateCallsContext.Provider value={privateCalls}>
          {children}
          {/* Overlay global: la llamada entrante suena esté donde esté el usuario. */}
          <IncomingCallModal />
        </PrivateCallsContext.Provider>
      </VoiceSessionContext.Provider>
    </VoiceContext.Provider>
  );
}
