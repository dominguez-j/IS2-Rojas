import {createAudioAnalyser, type LocalAudioTrack} from 'livekit-client';

/** Volumen (0 a 1) desde el que se considera que hay voz. */
const SPEAKING_LEVEL = 0.04;
const SAMPLE_MS = 50;
/** Silencio necesario para apagar el indicador; evita que parpadee entre palabras. */
const RELEASE_MS = 400;

/**
 * Indicador de "hablando" propio medido en el navegador. El de LiveKit llega del
 * servidor cada medio segundo y suavizado, así que el recuadro propio se pintaba
 * tarde. Se prende en cuanto hay voz y se apaga tras un silencio corto.
 */
export function watchLocalSpeaking(
  track: LocalAudioTrack,
  onChange: (speaking: boolean) => void,
): (() => void) | null {
  let analyser: ReturnType<typeof createAudioAnalyser>;
  try {
    analyser = createAudioAnalyser(track);
  } catch {
    return null;
  }
  let speaking = false;
  let lastVoiceAt = 0;
  const timer = setInterval(() => {
    const now = Date.now();
    if (analyser.calculateVolume() >= SPEAKING_LEVEL) lastVoiceAt = now;
    const next = now - lastVoiceAt < RELEASE_MS;
    if (next !== speaking) {
      speaking = next;
      onChange(speaking);
    }
  }, SAMPLE_MS);
  return () => {
    clearInterval(timer);
    void analyser.cleanup().catch(() => undefined);
  };
}
