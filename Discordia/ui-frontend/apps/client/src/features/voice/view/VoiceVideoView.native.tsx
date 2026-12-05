import {StyleSheet} from 'react-native';
import type {VideoTrack} from 'livekit-client';

/**
 * En Android/iOS la pista se dibuja con el `VideoView` de `@livekit/react-native`.
 * Se carga recién al mostrar un video: el módulo nativo de WebRTC no existe en
 * Expo Go ni en Jest, y así el canal de voz sigue funcionando sin cámara.
 */
export function VoiceVideoView({
  track,
  mirror = false,
  fit = 'cover',
}: {
  track: VideoTrack;
  mirror?: boolean;
  fit?: 'cover' | 'contain';
}) {
  const {VideoView} =
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    require('@livekit/react-native') as typeof import('@livekit/react-native');
  return (
    <VideoView
      videoTrack={track}
      mirror={mirror}
      objectFit={fit}
      style={StyleSheet.absoluteFill}
    />
  );
}
