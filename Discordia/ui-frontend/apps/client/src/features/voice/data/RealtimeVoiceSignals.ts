import {Subscription} from 'rxjs';
import {z} from 'zod';

import type {
  RealtimeEventSource,
  RealtimeFrame,
} from '../../../shared/realtime/model/RealtimeEventSource';
import type {CallSignals, ParticipantSignals} from '../model/VoiceModel';

const callRefreshSchema = z.object({
  type: z.literal('call-refresh'),
  callId: z.guid(),
});
const participantsRefreshSchema = z.object({
  type: z.literal('voice-participants-refresh'),
  serverId: z.guid(),
  channelId: z.guid(),
});

/**
 * Avisa con cada frame que cumpla `matches` y también al reconectarse el socket: los frames no
 * tienen replay y algo pudo cambiar mientras estaba caído. La primera conexión no avisa.
 */
function subscribeToFrames(
  source: RealtimeEventSource,
  matches: (frame: RealtimeFrame) => boolean,
  listener: () => void,
): () => void {
  const subscriptions = new Subscription();
  subscriptions.add(
    source.frames$.subscribe(frame => {
      if (matches(frame)) listener();
    }),
  );
  let disconnected = false;
  subscriptions.add(
    source.connectionState$.subscribe(({status}) => {
      if (status === 'disconnected') disconnected = true;
      if (status === 'ready' && disconnected) {
        disconnected = false;
        listener();
      }
    }),
  );
  return () => subscriptions.unsubscribe();
}

/**
 * Avisos de llamadas desde el websocket de messaging (ADR-015): el frame `call-refresh` que
 * messaging reenvía cuando voice-service publica un cambio de estado.
 */
export function realtimeCallSignals(source: RealtimeEventSource): CallSignals {
  return {
    subscribe: listener =>
      subscribeToFrames(
        source,
        frame => callRefreshSchema.safeParse(frame).success,
        listener,
      ),
  };
}

/**
 * Avisos de participantes de voz: el frame `voice-participants-refresh` que messaging manda a
 * quienes observan el servidor cuando el webhook de LiveKit informa una entrada o salida.
 */
export function realtimeParticipantSignals(
  source: RealtimeEventSource,
): ParticipantSignals {
  return {
    subscribe: (serverId, listener) => {
      const wanted = serverId.toLowerCase();
      return subscribeToFrames(
        source,
        frame => {
          const parsed = participantsRefreshSchema.safeParse(frame);
          return (
            parsed.success && parsed.data.serverId.toLowerCase() === wanted
          );
        },
        listener,
      );
    },
  };
}
