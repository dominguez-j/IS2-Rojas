import type {VideoTrack} from 'livekit-client';

/** En la web la pantalla completa la da la Fullscreen API (useElementFullscreen). */
export const LANDSCAPE_FULLSCREEN = false;

export function LandscapeScreen(_props: {
  track: VideoTrack;
  name: string;
  onExit: () => void;
}) {
  return null;
}
