import type {VideoTrack} from 'livekit-client';

export interface VoiceParticipant {
  username: string;
  muted: boolean;
  /** El usuario local decidió no escuchar a este participante. */
  locallyMuted?: boolean;
  /** Solo se conoce dentro de la sala; la lista de la barra de canales no lo trae. */
  speaking?: boolean;
  /** El usuario de esta sesión. */
  isLocal?: boolean;
  /** Pista de la cámara si la está transmitiendo; sin ella se muestra el avatar. */
  video?: VideoTrack;
  /** Pista de la pantalla que está compartiendo; va en un recuadro aparte del de la cámara. */
  screen?: VideoTrack;
  /** La pantalla compartida trae audio (no siempre: depende del navegador y de qué se comparte). */
  screenAudio?: boolean;
  /** El usuario local decidió no escuchar el audio de la pantalla de este participante. */
  screenLocallyMuted?: boolean;
  /**
   * Solo del participante local: cortó el audio de su pantalla para todos sin dejar
   * de compartirla. En ese caso `screenAudio` sigue en `true`, porque la pista existe.
   */
  screenAudioMuted?: boolean;
  /** No escucha la sala. Lo publica cada cliente: ensordecerse no cambia ninguna pista. */
  deafened?: boolean;
  /** En la barra de canales, donde no hay pistas: la cámara está prendida. */
  camera?: boolean;
  /** En la barra de canales, donde no hay pistas: está compartiendo pantalla. */
  screenSharing?: boolean;
}

/** Dónde y con qué token conectarse a la sala de un canal de voz. */
export interface VoiceAccess {
  url: string;
  token: string;
}

/** Participantes conectados por id de canal de voz. */
export type VoiceParticipantsByChannel = Record<string, VoiceParticipant[]>;

/** Estado de una llamada privada 1:1 en el voice-service. */
export type PrivateCallStatus =
  'RINGING' | 'ACTIVE' | 'REJECTED' | 'MISSED' | 'ENDED';

/** Llamada privada 1:1 entre dos usuarios de una conversación directa. */
export interface PrivateCall {
  callId: string;
  conversationId: string;
  caller: string;
  callee: string;
  status: PrivateCallStatus;
  video: boolean;
  createdAt: string;
}

/** Llamada privada junto con el acceso a su sala de LiveKit. */
export interface PrivateCallAccess {
  call: PrivateCall;
  access: VoiceAccess;
}

export interface VoiceRepository {
  join(serverId: string, channelId: string): Promise<VoiceAccess>;
  participants(serverId: string): Promise<VoiceParticipantsByChannel>;
  startCall(conversationId: string, video: boolean): Promise<PrivateCallAccess>;
  incomingCalls(): Promise<PrivateCall[]>;
  /** Llamada propia en curso (sonando o activa), o `null` si no hay ninguna. */
  currentCall(): Promise<PrivateCall | null>;
  getCall(callId: string): Promise<PrivateCall>;
  acceptCall(callId: string): Promise<PrivateCallAccess>;
  rejectCall(callId: string): Promise<PrivateCall>;
  endCall(callId: string): Promise<PrivateCall>;
}

/**
 * Avisos de que las llamadas privadas del usuario pueden haber cambiado: el cliente vuelve a
 * consultar a voice-service. No traen estado y pueden perderse o repetirse.
 */
export interface CallSignals {
  /** Registra el listener y devuelve cómo desuscribirlo. */
  subscribe(listener: () => void): () => void;
}

/**
 * Avisos de que cambió quién está en algún canal de voz del servidor: el cliente vuelve a pedir
 * los participantes. Tampoco traen estado y pueden perderse o repetirse.
 */
export interface ParticipantSignals {
  subscribe(serverId: string, listener: () => void): () => void;
}

/** Conexión de audio a una sala. Una instancia por cada vez que el usuario entra a un canal. */
export interface VoiceConnection {
  connect(
    access: VoiceAccess,
    options: {muted: boolean; deafened: boolean},
  ): Promise<void>;
  disconnect(): Promise<void>;
  setMuted(muted: boolean): Promise<void>;
  setDeafened(deafened: boolean): void;
  setParticipantMuted(username: string, muted: boolean): void;
  /** Como `setParticipantMuted`, pero para el audio de su pantalla compartida. */
  setScreenAudioMuted(username: string, muted: boolean): void;
  /** Corta (o vuelve a transmitir) para todos el audio de la pantalla propia. */
  setOwnScreenAudioMuted(muted: boolean): Promise<void>;
  setCameraEnabled(enabled: boolean): Promise<void>;
  /** Si este dispositivo puede capturar la pantalla (no en navegadores móviles ni en iOS). */
  canShareScreen(): boolean;
  /** Lanza `ScreenShareCancelledError` si el usuario cierra el selector sin elegir qué compartir. */
  setScreenShareEnabled(enabled: boolean): Promise<void>;
  onParticipantsChanged(
    listener: (participants: VoiceParticipant[]) => void,
  ): void;
  /** Se llama si la sala se cae sin que el usuario haya salido. */
  onDisconnected(listener: () => void): void;
}

export class VoiceAccessDeniedError extends Error {
  constructor() {
    super('No tenés permiso para entrar a este canal de voz.');
    this.name = 'VoiceAccessDeniedError';
  }
}

/** El usuario cerró el selector de pantalla: no es un error que haya que mostrarle. */
export class ScreenShareCancelledError extends Error {
  constructor() {
    super('Se canceló compartir pantalla.');
    this.name = 'ScreenShareCancelledError';
  }
}

/** Ya hay una llamada en curso: no se puede iniciar otra. */
export class PrivateCallBusyError extends Error {
  constructor() {
    super('Ya hay una llamada en curso.');
    this.name = 'PrivateCallBusyError';
  }
}

/** Alguna de las dos partes bloqueó a la otra. */
export class PrivateCallBlockedError extends Error {
  constructor() {
    super('No podés llamar a este usuario porque hay un bloqueo.');
    this.name = 'PrivateCallBlockedError';
  }
}

/** La conversación no permite llamar en este momento (p. ej. no existe). */
export class PrivateCallUnavailableError extends Error {
  constructor() {
    super('No se pudo iniciar la llamada con este usuario.');
    this.name = 'PrivateCallUnavailableError';
  }
}
