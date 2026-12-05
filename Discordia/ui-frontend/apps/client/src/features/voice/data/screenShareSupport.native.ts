import {Dimensions, Platform} from 'react-native';
import type {LocalVideoTrack, TrackPublishOptions} from 'livekit-client';

/**
 * Android captura la pantalla con MediaProjection (servicio en primer plano que
 * habilita el plugin de LiveKit en `app.json`). iOS necesitaría una Broadcast
 * Extension que la app no tiene, así que ahí no se ofrece.
 */
export function deviceSupportsScreenShare(): boolean {
  return Platform.OS === 'android';
}

/** Lado largo máximo de lo que se envía: el resto se achica antes de codificar. */
const MAX_SCREEN_SIDE = 1280;

/**
 * Android captura a la resolución física del panel (p. ej. 1080×2400). Muchos
 * codificadores de hardware no aceptan más de 1920 de lado, así que WebRTC cae al
 * de software y, con simulcast, alterna capas. Cada cambio de capa espera un
 * cuadro completo, y la captura de Android solo entrega cuadros cuando la pantalla
 * cambia: con la pantalla quieta los demás la ven en negro. Por eso se publica una
 * sola capa, más liviana.
 */
export const screenSharePublishOptions: TrackPublishOptions = {
  simulcast: false,
  screenShareEncoding: {maxBitrate: 1_500_000, maxFramerate: 15},
};

/** Achica la pantalla compartida para que el lado largo no pase de 1280. */
export async function limitScreenShareResolution(
  track: LocalVideoTrack | undefined,
): Promise<void> {
  const sender = track?.sender;
  if (!sender) return;
  const {width, height, scale} = Dimensions.get('screen');
  const longSide = Math.max(width, height) * scale;
  const factor = longSide / MAX_SCREEN_SIDE;
  if (factor <= 1) return;
  const parameters = sender.getParameters();
  if (!parameters.encodings?.length) return;
  for (const encoding of parameters.encodings) {
    encoding.scaleResolutionDownBy = factor;
  }
  await sender.setParameters(parameters);
}
