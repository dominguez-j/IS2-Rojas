import type {LocalAudioTrack} from 'livekit-client';

/**
 * En Android/iOS no hay `AudioContext` para medir el micrófono: el indicador de
 * "hablando" propio sigue el que calcula LiveKit en el servidor.
 */
export function watchLocalSpeaking(
  _track: LocalAudioTrack,
  _onChange: (speaking: boolean) => void,
): (() => void) | null {
  return null;
}
