import {createContext, useContext} from 'react';

import type {
  CallSignals,
  ParticipantSignals,
  VoiceConnection,
  VoiceRepository,
} from '../model/VoiceModel';

export type VoiceDependencies = {
  repository: VoiceRepository;
  createConnection: () => VoiceConnection;
  /** Avisos de cambios de llamadas (websocket). Sin ellos, solo queda el sondeo de respaldo. */
  callSignals?: CallSignals;
  /** Avisos de cambios de participantes (websocket). Sin ellos, solo queda el sondeo de respaldo. */
  participantSignals?: ParticipantSignals;
};

export const VoiceContext = createContext<VoiceDependencies | null>(null);

/**
 * Dependencias de voz que compone la ruta con `VoiceProvider`. Fuera del provider
 * devuelve `null` y las vistas se muestran sin voz en lugar de fallar.
 */
export function useVoiceDependencies(): VoiceDependencies | null {
  return useContext(VoiceContext);
}
