import type {LocalVideoTrack, TrackPublishOptions} from 'livekit-client';

/**
 * En web se puede compartir solo si el navegador implementa `getDisplayMedia`:
 * los de escritorio sí; Chrome de Android y Safari de iOS no.
 */
export function deviceSupportsScreenShare(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    typeof navigator.mediaDevices?.getDisplayMedia === 'function'
  );
}

/** En web se usan los valores de LiveKit: el navegador repite el último cuadro. */
export const screenSharePublishOptions: TrackPublishOptions | undefined =
  undefined;

/** En web el navegador ya adapta la resolución de la captura. */
export async function limitScreenShareResolution(
  _track: LocalVideoTrack | undefined,
): Promise<void> {}
