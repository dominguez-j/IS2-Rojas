import {AudioSession, registerGlobals} from '@livekit/react-native';
import type {RemoteTrack} from 'livekit-client';

let globalsRegistered = false;

/**
 * En Android/iOS `livekit-client` necesita las APIs de WebRTC que expone
 * `@livekit/react-native-webrtc` (registerGlobals) y una sesión de audio activa
 * para usar el micrófono y el parlante.
 */
export async function startVoiceAudio(): Promise<void> {
  if (!globalsRegistered) {
    registerGlobals();
    globalsRegistered = true;
  }
  await AudioSession.startAudioSession();
}

export async function stopVoiceAudio(): Promise<void> {
  await AudioSession.stopAudioSession();
}

/** En Android/iOS el WebRTC nativo reproduce solo el audio de los demás. */
export function playRemoteAudio(_track: RemoteTrack): void {}

export function stopRemoteAudio(_track: RemoteTrack): void {}
