import {useEffect, useState} from 'react';

import type {VoiceParticipantsByChannel} from '../model/VoiceModel';
import {useVoiceDependencies} from './VoiceContext';
import {startPoller} from './voicePolling';

/**
 * Respaldo para refrescar quién está en cada canal de voz con la app visible. Las entradas y
 * salidas llegan antes por el aviso `voice-participants-refresh` del websocket (webhook de
 * LiveKit); este sondeo cubre los avisos perdidos y los cambios de mute, que no generan aviso.
 */
export const VOICE_PARTICIPANTS_REFRESH_MS = 30_000;

const NO_PARTICIPANTS: VoiceParticipantsByChannel = {};

/**
 * Participantes conectados a los canales de voz del servidor. Se refrescan con el aviso del
 * websocket cuando alguien entra o sale, y con un sondeo lento de respaldo. Con la app oculta
 * no sondea (nadie mira la barra) y al volver refresca enseguida. Con `serverId` nulo (sin
 * servidor o sin canales de voz) no consulta nada.
 */
export function useVoiceParticipants(
  serverId: string | null,
): VoiceParticipantsByChannel {
  const voice = useVoiceDependencies();
  // Se guarda de qué servidor es la lista para no mostrarla en otro al cambiar de servidor.
  const [loaded, setLoaded] = useState<{
    serverId: string;
    participants: VoiceParticipantsByChannel;
  } | null>(null);

  useEffect(() => {
    if (!voice || !serverId) return;

    let active = true;
    const signals = voice.participantSignals;
    // Si falla una consulta se conserva la última lista y la próxima se espacia.
    const stop = startPoller({
      intervalMs: VOICE_PARTICIPANTS_REFRESH_MS,
      hiddenIntervalMs: null,
      immediate: true,
      wake: signals && (now => signals.subscribe(serverId, now)),
      poll: async () => {
        const participants = await voice.repository.participants(serverId);
        if (active) setLoaded({serverId, participants});
        return 'continue';
      },
    });
    return () => {
      active = false;
      stop();
    };
  }, [voice, serverId]);

  return loaded && loaded.serverId === serverId
    ? loaded.participants
    : NO_PARTICIPANTS;
}
