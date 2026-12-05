import {Track, type RemoteTrack} from 'livekit-client';

/** En web el navegador ya trae WebRTC y maneja el audio: no hay nada que preparar. */
export async function startVoiceAudio(): Promise<void> {}

export async function stopVoiceAudio(): Promise<void> {}

/**
 * En web, `livekit-client` no reproduce solo el audio de los demás: cada pista
 * tiene que estar adjunta a un `<audio>` de la página.
 */
export function playRemoteAudio(track: RemoteTrack): void {
  if (track.kind !== Track.Kind.Audio) return;
  document.body.appendChild(track.attach());
}

export function stopRemoteAudio(track: RemoteTrack): void {
  for (const element of track.detach()) {
    element.remove();
  }
}
