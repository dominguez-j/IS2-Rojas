import {Dimensions} from 'react-native';
import type {LocalVideoTrack} from 'livekit-client';

import {
  limitScreenShareResolution,
  screenSharePublishOptions,
} from '../data/screenShareSupport';

/** Pista con un sender falso que guarda los parámetros que se le aplican. */
function trackWithSender(encodings: RTCRtpEncodingParameters[]) {
  const sender = {
    getParameters: jest.fn(() => ({encodings})),
    setParameters: jest.fn(async () => {}),
  };
  return {track: {sender} as unknown as LocalVideoTrack, sender};
}

describe('screenShareSupport (Android)', () => {
  const original = Dimensions.get('screen');
  afterEach(() => Dimensions.set({screen: original}));

  it('publica la pantalla en una sola capa', () => {
    expect(screenSharePublishOptions?.simulcast).toBe(false);
    expect(screenSharePublishOptions?.screenShareEncoding?.maxFramerate).toBe(
      15,
    );
  });

  it('achica la captura para que el lado largo no pase de 1280', async () => {
    // 1080×2400 físicos: 360×800 puntos a escala 3.
    Dimensions.set({screen: {...original, width: 360, height: 800, scale: 3}});
    const {track, sender} = trackWithSender([{}]);

    await limitScreenShareResolution(track);

    expect(sender.setParameters).toHaveBeenCalledWith({
      encodings: [{scaleResolutionDownBy: 2400 / 1280}],
    });
  });

  it('no toca una pantalla que ya es chica ni una pista sin sender', async () => {
    Dimensions.set({screen: {...original, width: 400, height: 600, scale: 2}});
    const {track, sender} = trackWithSender([{}]);

    await limitScreenShareResolution(track);
    await limitScreenShareResolution(undefined);

    expect(sender.setParameters).not.toHaveBeenCalled();
  });
});
