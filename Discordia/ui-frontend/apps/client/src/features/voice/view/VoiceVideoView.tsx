import {useEffect, useRef} from 'react';
import type {VideoTrack} from 'livekit-client';

/**
 * En web la pista de LiveKit se adjunta a un `<video>` de la página, igual que
 * el audio se adjunta a un `<audio>` (ver `voiceAudioSession`).
 */
export function VoiceVideoView({
  track,
  mirror = false,
  fit = 'cover',
}: {
  track: VideoTrack;
  mirror?: boolean;
  /** `contain` para la pantalla compartida: se ve entera, sin recortar los bordes. */
  fit?: 'cover' | 'contain';
}) {
  const videoRef = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const element = videoRef.current;
    if (!element) return;
    track.attach(element);
    return () => {
      track.detach(element);
    };
  }, [track]);

  return (
    <video
      ref={videoRef}
      autoPlay
      playsInline
      // El audio viaja por su propia pista: el <video> solo muestra la imagen.
      muted
      data-testid="voice-participant-video"
      style={{
        position: 'absolute',
        inset: 0,
        width: '100%',
        height: '100%',
        objectFit: fit,
        transform: mirror ? 'scaleX(-1)' : undefined,
      }}
    />
  );
}
