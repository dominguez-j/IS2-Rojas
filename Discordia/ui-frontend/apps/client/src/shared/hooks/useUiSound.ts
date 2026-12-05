import {useCallback, useEffect} from 'react';
import {useAudioPlayer} from 'expo-audio';

/**
 * Sonidos cortos de interfaz, todos de la misma familia (MP3 mono, 22 kHz,
 * 56 kbps): lo que prende algo sube de tono y lo que lo apaga baja.
 */
const sources = {
  signIn: require('../../../assets/sounds/sign-in.mp3'),
  voiceJoin: require('../../../assets/sounds/voice-join.mp3'),
  voiceLeave: require('../../../assets/sounds/voice-leave.mp3'),
  mute: require('../../../assets/sounds/mute.mp3'),
  unmute: require('../../../assets/sounds/unmute.mp3'),
  deafen: require('../../../assets/sounds/deafen.mp3'),
  undeafen: require('../../../assets/sounds/undeafen.mp3'),
  cameraOn: require('../../../assets/sounds/camera-on.mp3'),
  cameraOff: require('../../../assets/sounds/camera-off.mp3'),
  screenShareStart: require('../../../assets/sounds/screen-share-start.mp3'),
  screenShareStop: require('../../../assets/sounds/screen-share-stop.mp3'),
  message: require('../../../assets/sounds/message.mp3'),
  callIncoming: require('../../../assets/sounds/call-incoming.mp3'),
  callOutgoing: require('../../../assets/sounds/call-outgoing.mp3'),
} as const;

export type UiSound = keyof typeof sources;

export function useUiSound(sound: UiSound) {
  const player = useAudioPlayer(sources[sound]);

  return useCallback(() => {
    void player
      .seekTo(0)
      .then(() => player.play())
      .catch(() => undefined);
  }, [player]);
}

/**
 * Repite el sonido mientras `active` sea verdadero (p. ej. una llamada que está
 * sonando) y lo corta al volver a falso o al desmontar.
 */
export function useUiSoundLoop(sound: UiSound, active: boolean) {
  const player = useAudioPlayer(sources[sound]);

  useEffect(() => {
    if (!active) return;
    // expo-audio solo repite asignando `loop` en el reproductor: no hay opción
    // del hook ni método para hacerlo.
    // eslint-disable-next-line react-hooks/immutability
    player.loop = true;
    void player
      .seekTo(0)
      .then(() => player.play())
      .catch(() => undefined);
    return () => {
      try {
        player.pause();
        player.loop = false;
      } catch {
        // El reproductor pudo liberarse al desmontar.
      }
    };
  }, [active, player]);
}
