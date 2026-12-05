import type {VoiceParticipant} from '../model/VoiceModel';
import {useVoiceSession} from './useVoiceSession';

/**
 * Quién habla en un canal de voz de la barra. La lista llega de voice-service cada
 * tanto y no trae ese dato, que cambia varias veces por segundo; la sesión de
 * LiveKit sí lo tiene en vivo, pero solo del canal en el que está el usuario. En
 * los demás canales nadie figura hablando.
 */
export function useLiveSpeaking(
  channelId: string,
  participants: VoiceParticipant[],
): VoiceParticipant[] {
  const session = useVoiceSession();
  if (session.status !== 'connected' || session.room?.channelId !== channelId) {
    return participants;
  }
  const speaking = new Set(
    session.participants
      .filter(participant => participant.speaking)
      .map(participant => participant.username),
  );
  return participants.map(participant => ({
    ...participant,
    speaking: speaking.has(participant.username),
  }));
}
