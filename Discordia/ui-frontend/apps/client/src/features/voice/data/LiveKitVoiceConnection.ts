import {
  Room,
  RoomEvent,
  Track,
  type LocalTrackPublication,
  type Participant,
  type RemoteParticipant,
  type RemoteTrack,
  type VideoTrack,
} from 'livekit-client';

import {
  ScreenShareCancelledError,
  type VoiceAccess,
  type VoiceConnection,
  type VoiceParticipant,
} from '../model/VoiceModel';
import {watchLocalSpeaking} from './localSpeakingMeter';
import {
  deviceSupportsScreenShare,
  limitScreenShareResolution,
  screenSharePublishOptions,
} from './screenShareSupport';
import {
  playRemoteAudio,
  startVoiceAudio,
  stopRemoteAudio,
  stopVoiceAudio,
} from './voiceAudioSession';

/** Atributo de LiveKit que lee voice-service para la barra de canales. */
const DEAFENED_ATTRIBUTE = 'deafened';

/** Eventos de la sala que cambian quién está o cómo se lo ve (silenciado, hablando, con cámara). */
const PARTICIPANT_EVENTS = [
  RoomEvent.ParticipantConnected,
  RoomEvent.ParticipantDisconnected,
  // Quien entra después publica su micrófono recién después de conectarse.
  RoomEvent.TrackPublished,
  RoomEvent.TrackUnpublished,
  RoomEvent.TrackMuted,
  RoomEvent.TrackUnmuted,
  RoomEvent.LocalTrackPublished,
  RoomEvent.LocalTrackUnpublished,
  RoomEvent.ActiveSpeakersChanged,
  // Así llega cuando otro se ensordece.
  RoomEvent.ParticipantAttributesChanged,
  // La pista de video de los demás recién se puede mostrar cuando termina la suscripción.
  RoomEvent.TrackSubscribed,
  RoomEvent.TrackUnsubscribed,
] as const;

/** Sala de LiveKit (ADR-004): el audio viaja directo entre el cliente y LiveKit. */
export class LiveKitVoiceConnection implements VoiceConnection {
  private room: Room | null = null;
  private deafened = false;
  /** Preferencias locales de esta llamada; nunca modifican el audio que reciben los demás. */
  private readonly mutedParticipants = new Set<string>();
  /** Participantes cuya pantalla compartida el usuario local no quiere escuchar. */
  private readonly mutedScreens = new Set<string>();
  /** Pistas de los demás que se están reproduciendo, para soltarlas al salir. */
  private readonly remoteTracks = new Set<RemoteTrack>();
  private participantsListener: (participants: VoiceParticipant[]) => void =
    () => {};
  private disconnectedListener: () => void = () => {};
  /** Medición local del micrófono propio; `null` cuando la plataforma no la permite. */
  private stopLocalMeter: (() => void) | null = null;
  private localSpeaking: boolean | null = null;

  async connect(
    access: VoiceAccess,
    options: {muted: boolean; deafened: boolean},
  ) {
    await startVoiceAudio();
    // La sala se crea recién acá: en mobile, WebRTC existe solo después de startVoiceAudio.
    const room = new Room();
    this.room = room;
    this.deafened = options.deafened;

    for (const event of PARTICIPANT_EVENTS) {
      room.on(event, this.notifyParticipants);
    }
    room.on(RoomEvent.TrackSubscribed, this.handleTrackSubscribed);
    room.on(RoomEvent.TrackUnsubscribed, this.handleTrackUnsubscribed);
    room.on(RoomEvent.Disconnected, this.handleDisconnected);
    room.on(RoomEvent.LocalTrackPublished, this.handleLocalTrackPublished);
    room.on(RoomEvent.LocalTrackUnpublished, this.handleLocalTrackUnpublished);

    await room.connect(access.url, access.token);
    await room.localParticipant.setMicrophoneEnabled(!options.muted);
    this.publishDeafened();
    this.notifyParticipants();
  }

  async disconnect() {
    const room = this.room;
    this.room = null;
    if (!room) return;
    room.off(RoomEvent.Disconnected, this.handleDisconnected);
    this.stopLocalSpeaking();
    await room.disconnect();
    this.stopAllRemoteAudio();
    this.mutedParticipants.clear();
    this.mutedScreens.clear();
    await stopVoiceAudio();
  }

  async setMuted(muted: boolean) {
    await this.room?.localParticipant.setMicrophoneEnabled(!muted);
  }

  async setCameraEnabled(enabled: boolean) {
    await this.room?.localParticipant.setCameraEnabled(enabled);
  }

  canShareScreen() {
    return deviceSupportsScreenShare();
  }

  /**
   * Pide también el audio de lo compartido. Solo llega si el navegador lo da
   * (Chrome y Edge, al compartir una pestaña o la pantalla en Windows); si no,
   * se comparte solo la imagen. En Android WebRTC captura solo la imagen, y se
   * publica en una sola capa y más chica (ver `screenSharePublishOptions`).
   */
  async setScreenShareEnabled(enabled: boolean) {
    try {
      const publication =
        await this.room?.localParticipant.setScreenShareEnabled(
          enabled,
          {audio: true},
          screenSharePublishOptions,
        );
      if (enabled) await limitScreenShareResolution(publication?.videoTrack);
    } catch (cause) {
      if (enabled && isPickerCancelled(cause))
        throw new ScreenShareCancelledError();
      throw cause;
    }
  }

  setDeafened(deafened: boolean) {
    this.deafened = deafened;
    this.applyParticipantVolumes();
    this.publishDeafened();
    this.notifyParticipants();
  }

  /**
   * Publica si está ensordecido como atributo del participante: los de la sala lo
   * ven al instante y voice-service lo informa en la barra de canales. Si falla
   * (p. ej. un token sin permiso para sus atributos) solo se pierde el indicador.
   */
  private publishDeafened() {
    void this.room?.localParticipant
      .setAttributes({[DEAFENED_ATTRIBUTE]: String(this.deafened)})
      .catch(() => undefined);
  }

  setParticipantMuted(username: string, muted: boolean) {
    if (muted) this.mutedParticipants.add(username);
    else this.mutedParticipants.delete(username);
    this.applyParticipantVolume(username);
  }

  async setOwnScreenAudioMuted(muted: boolean) {
    const publication = this.room?.localParticipant.getTrackPublication(
      Track.Source.ScreenShareAudio,
    );
    if (!publication) return;
    if (muted) await publication.mute();
    else await publication.unmute();
    this.notifyParticipants();
  }

  setScreenAudioMuted(username: string, muted: boolean) {
    if (muted) this.mutedScreens.add(username);
    else this.mutedScreens.delete(username);
    this.applyParticipantVolume(username);
  }

  onParticipantsChanged(listener: (participants: VoiceParticipant[]) => void) {
    this.participantsListener = listener;
  }

  onDisconnected(listener: () => void) {
    this.disconnectedListener = listener;
  }

  private readonly notifyParticipants = () => {
    const room = this.room;
    if (!room) return;
    const screenAudio = room.localParticipant.getTrackPublication(
      Track.Source.ScreenShareAudio,
    );
    const measured = {
      ...toVoiceParticipant(room.localParticipant, true),
      deafened: this.deafened,
      // La propia se informa aunque esté cortada, para poder volver a transmitirla.
      screenAudio: !!screenAudio,
      screenAudioMuted: !!screenAudio?.isMuted,
    };
    const local =
      this.localSpeaking === null
        ? measured
        : {...measured, speaking: this.localSpeaking && !measured.muted};
    this.participantsListener([
      local,
      ...[...room.remoteParticipants.values()].map(p =>
        toVoiceParticipant(p, false),
      ),
    ]);
  };

  private readonly handleLocalTrackPublished = (
    publication: LocalTrackPublication,
  ) => {
    const track = publication?.audioTrack;
    if (publication?.source !== Track.Source.Microphone || !track) return;
    this.stopLocalSpeaking();
    this.stopLocalMeter = watchLocalSpeaking(track, speaking => {
      this.localSpeaking = speaking;
      this.notifyParticipants();
    });
    if (this.stopLocalMeter) this.localSpeaking = false;
  };

  private readonly handleLocalTrackUnpublished = (
    publication: LocalTrackPublication,
  ) => {
    if (publication?.source === Track.Source.Microphone) {
      this.stopLocalSpeaking();
    }
  };

  private stopLocalSpeaking() {
    this.stopLocalMeter?.();
    this.stopLocalMeter = null;
    this.localSpeaking = null;
  }

  private readonly handleTrackSubscribed = (track: RemoteTrack) => {
    playRemoteAudio(track);
    this.remoteTracks.add(track);
    this.applyParticipantVolumes();
  };

  private readonly handleTrackUnsubscribed = (track: RemoteTrack) => {
    stopRemoteAudio(track);
    this.remoteTracks.delete(track);
  };

  private stopAllRemoteAudio() {
    for (const track of this.remoteTracks) {
      stopRemoteAudio(track);
    }
    this.remoteTracks.clear();
  }

  /** Ensordecer domina las preferencias individuales; ambas son estrictamente locales. */
  private applyParticipantVolumes() {
    for (const participant of this.room?.remoteParticipants.values() ?? []) {
      this.setVolume(participant);
    }
  }

  private applyParticipantVolume(username: string) {
    const participant = this.room?.remoteParticipants.get(username);
    if (participant) this.setVolume(participant);
  }

  /** El micrófono y el audio de la pantalla tienen volumen aparte; ensordecer corta los dos. */
  private setVolume(participant: RemoteParticipant) {
    const {identity} = participant;
    participant.setVolume(
      this.deafened || this.mutedParticipants.has(identity) ? 0 : 1,
      Track.Source.Microphone,
    );
    participant.setVolume(
      this.deafened || this.mutedScreens.has(identity) ? 0 : 1,
      Track.Source.ScreenShareAudio,
    );
  }

  private readonly handleDisconnected = () => {
    this.room = null;
    this.stopLocalSpeaking();
    this.stopAllRemoteAudio();
    this.mutedParticipants.clear();
    this.mutedScreens.clear();
    void stopVoiceAudio();
    this.disconnectedListener();
  };
}

function toVoiceParticipant(
  participant: Participant,
  isLocal: boolean,
): VoiceParticipant {
  return {
    username: participant.identity,
    muted: !participant.isMicrophoneEnabled,
    speaking: participant.isSpeaking,
    isLocal,
    video: videoTrack(participant, Track.Source.Camera),
    screen: videoTrack(participant, Track.Source.ScreenShare),
    screenAudio: hasLiveTrack(participant, Track.Source.ScreenShareAudio),
    deafened: participant.attributes?.[DEAFENED_ATTRIBUTE] === 'true',
  };
}

function hasLiveTrack(participant: Participant, source: Track.Source): boolean {
  const publication = participant.getTrackPublication(source);
  return !!publication && !publication.isMuted;
}

/** La pista solo si está llegando: apagada o sin suscribir no se muestra. */
function videoTrack(
  participant: Participant,
  source: Track.Source,
): VideoTrack | undefined {
  const publication = participant.getTrackPublication(source);
  if (!publication || publication.isMuted) return undefined;
  return publication.videoTrack;
}

/**
 * Cerrar el selector llega como `NotAllowedError`: en web es el nombre del
 * DOMException y en Android el mensaje del error nativo. Si lo bloquea el
 * sistema operativo (p. ej. el permiso de grabar pantalla en macOS) sí es un error.
 */
function isPickerCancelled(cause: unknown): boolean {
  if (!(cause instanceof Object)) return false;
  const {name, message} = cause as {name?: unknown; message?: unknown};
  const text = typeof message === 'string' ? message : '';
  return (
    (name === 'NotAllowedError' || text === 'NotAllowedError') &&
    !/system/i.test(text)
  );
}
