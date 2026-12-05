import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';

import {
  ScreenShareCancelledError,
  VoiceAccessDeniedError,
  type VoiceAccess,
  type VoiceConnection,
  type VoiceParticipant,
} from '../model/VoiceModel';
import type {VoiceDependencies} from './VoiceContext';
import {useUiSound} from '../../../shared/hooks/useUiSound';

export type VoiceRoomStatus = 'idle' | 'connecting' | 'connected';

const CAMERA_ERROR_MESSAGE =
  'No se pudo prender la cámara. Revisá el permiso de la cámara.';
const SCREEN_SHARE_ERROR_MESSAGE =
  'No se pudo compartir la pantalla. Revisá el permiso para grabar la pantalla.';

/** Error al entrar a una llamada privada 1:1 (la conexión a su sala falló). */
export const PRIVATE_CALL_CONNECT_ERROR =
  'No se pudo conectar a la llamada. Revisá el permiso del micrófono.';

/** Canal de voz al que se está entrando o en el que se está. */
export interface VoiceRoomTarget {
  serverId: string;
  serverName?: string;
  channelId: string;
  channelName: string;
  /** Solo en llamadas privadas 1:1: la sala es de esa llamada y colgarla la termina en el servidor. */
  call?: {callId: string; conversationId: string; peerUsername: string};
}

export interface VoiceJoinOptions {
  /** Acceso a la sala ya obtenido (llamadas 1:1). Sin él se pide `repository.join` del canal. */
  access?: () => Promise<VoiceAccess>;
  /** Prende la cámara al conectar; si no se puede, se queda solo con audio. */
  camera?: boolean;
}

export interface VoiceSession {
  available: boolean;
  status: VoiceRoomStatus;
  room: VoiceRoomTarget | null;
  participants: VoiceParticipant[];
  cameraOn: boolean;
  /** Este dispositivo puede compartir pantalla y hay una sala conectada. */
  screenShareAvailable: boolean;
  /** Sale de la pista publicada: si se corta desde el navegador, se apaga solo. */
  screenSharing: boolean;
  /** El error queda asociado al canal donde ocurrió, para mostrarlo solo en ese panel. */
  error: {channelId: string; message: string} | null;
  /** Resuelve `true` si quedó conectado a la sala. */
  join: (room: VoiceRoomTarget, options?: VoiceJoinOptions) => Promise<boolean>;
  leave: () => Promise<void>;
  toggleCamera: () => Promise<void>;
  toggleScreenShare: () => Promise<void>;
  toggleParticipantMute: (username: string) => void;
  /** Deja de escuchar (o vuelve a escuchar) el audio de la pantalla de otro, sin tocar su micrófono. */
  toggleScreenAudioMute: (username: string) => void;
  /** Corta para todos (o vuelve a transmitir) el audio de la pantalla propia, sin dejar de compartir. */
  toggleOwnScreenAudio: () => Promise<void>;
  setAudio: (audio: {muted: boolean; deafened: boolean}) => void;
}

const IDLE_SESSION: VoiceSession = {
  available: false,
  status: 'idle',
  room: null,
  participants: [],
  cameraOn: false,
  screenShareAvailable: false,
  screenSharing: false,
  error: null,
  join: async () => false,
  leave: async () => {},
  toggleCamera: async () => {},
  toggleScreenShare: async () => {},
  toggleParticipantMute: () => {},
  toggleScreenAudioMute: () => {},
  toggleOwnScreenAudio: async () => {},
  setAudio: () => {},
};

export const VoiceSessionContext = createContext<VoiceSession>(IDLE_SESSION);

/** Sesión de voz activa. Fuera de `VoiceProvider` devuelve una sesión sin voz disponible. */
export function useVoiceSession(): VoiceSession {
  return useContext(VoiceSessionContext);
}

/**
 * Conexión a la sala de voz que dura mientras está montado el `VoiceProvider`
 * (toda la pantalla de inicio). Así se puede ir a otro canal o servidor sin
 * cortar la llamada; solo se sale al colgar, al entrar a otro canal de voz o al
 * desmontar el provider (cerrar sesión). Nunca hay dos conexiones a la vez.
 */
export function useVoiceSessionState(
  voice: VoiceDependencies | null,
): VoiceSession {
  const playVoiceJoin = useUiSound('voiceJoin');
  const playVoiceLeave = useUiSound('voiceLeave');
  const playCameraOn = useUiSound('cameraOn');
  const playCameraOff = useUiSound('cameraOff');
  const playScreenShareStart = useUiSound('screenShareStart');
  const playScreenShareStop = useUiSound('screenShareStop');
  const [status, setStatus] = useState<VoiceRoomStatus>('idle');
  const [room, setRoom] = useState<VoiceRoomTarget | null>(null);
  const [participants, setParticipants] = useState<VoiceParticipant[]>([]);
  const [error, setError] = useState<VoiceSession['error']>(null);
  const [cameraOn, setCameraOn] = useState(false);
  const [canShareScreen, setCanShareScreen] = useState(false);
  // Mientras el selector de pantalla está abierto se ignoran más toques del botón.
  const screenSharePendingRef = useRef(false);
  const [mutedParticipants, setMutedParticipants] = useState<Set<string>>(
    () => new Set(),
  );
  const mutedParticipantsRef = useRef(new Set<string>());
  const [mutedScreens, setMutedScreens] = useState<Set<string>>(
    () => new Set(),
  );
  const mutedScreensRef = useRef(new Set<string>());
  const connectionRef = useRef<VoiceConnection | null>(null);
  // Estado de audio con el que se entra a la sala; `setAudio` lo mantiene al día.
  const audioRef = useRef({muted: false, deafened: false});

  const reset = useCallback(() => {
    connectionRef.current = null;
    setRoom(null);
    setParticipants([]);
    setCameraOn(false);
    setCanShareScreen(false);
    mutedParticipantsRef.current = new Set();
    setMutedParticipants(mutedParticipantsRef.current);
    mutedScreensRef.current = new Set();
    setMutedScreens(mutedScreensRef.current);
    setStatus('idle');
  }, []);

  const join = useCallback(
    async (
      target: VoiceRoomTarget,
      options: VoiceJoinOptions = {},
    ): Promise<boolean> => {
      if (!voice) return false;
      const previous = connectionRef.current;
      if (previous) {
        if (room?.channelId === target.channelId) return true;
        reset();
        await previous.disconnect();
      }

      setError(null);
      setRoom(target);
      setStatus('connecting');
      const connection = voice.createConnection();
      connectionRef.current = connection;
      connection.onParticipantsChanged(next => {
        if (connectionRef.current === connection) setParticipants(next);
      });
      connection.onDisconnected(() => {
        if (connectionRef.current === connection) reset();
      });

      try {
        const access = options.access
          ? await options.access()
          : await voice.repository.join(target.serverId, target.channelId);
        await connection.connect(access, audioRef.current);
        if (connectionRef.current !== connection) return false;
        setStatus('connected');
        playVoiceJoin();
        setCanShareScreen(connection.canShareScreen());
        if (options.camera) {
          try {
            await connection.setCameraEnabled(true);
            if (connectionRef.current === connection) setCameraOn(true);
          } catch {
            if (connectionRef.current === connection) {
              setError({
                channelId: target.channelId,
                message: CAMERA_ERROR_MESSAGE,
              });
            }
            void connection.setCameraEnabled(false).catch(() => undefined);
          }
        }
        return true;
      } catch (cause) {
        void connection.disconnect();
        if (connectionRef.current !== connection) return false;
        reset();
        setError({
          channelId: target.channelId,
          message:
            cause instanceof VoiceAccessDeniedError
              ? cause.message
              : target.call
                ? PRIVATE_CALL_CONNECT_ERROR
                : 'No se pudo conectar al canal de voz. Revisá el permiso del micrófono.',
        });
        return false;
      }
    },
    [voice, room, reset, playVoiceJoin],
  );

  /** En una llamada privada, colgar también la termina en el servidor (es idempotente). */
  const leave = useCallback(async () => {
    const connection = connectionRef.current;
    const callId = room?.call?.callId;
    reset();
    // El usuario ya colgó: si el corte no llega, se reintenta al volver a cargar las llamadas.
    if (connection) playVoiceLeave();
    if (callId) void voice?.repository.endCall(callId).catch(() => undefined);
    await connection?.disconnect();
  }, [reset, room, voice, playVoiceLeave]);

  /** Si la cámara no se puede prender (p. ej. permiso negado), se sigue en la sala solo con audio. */
  const toggleCamera = useCallback(async () => {
    const connection = connectionRef.current;
    if (!connection || !room) return;
    const enabled = !cameraOn;
    setError(null);
    setCameraOn(enabled);
    if (!enabled) playCameraOff();
    try {
      await connection.setCameraEnabled(enabled);
      // Prender suena recién cuando la cámara arrancó: si falla, avisa el error.
      if (enabled && connectionRef.current === connection) playCameraOn();
    } catch {
      if (connectionRef.current !== connection) return;
      setCameraOn(false);
      void connection.setCameraEnabled(false).catch(() => undefined);
      setError({channelId: room.channelId, message: CAMERA_ERROR_MESSAGE});
    }
  }, [cameraOn, room, playCameraOn, playCameraOff]);

  const screenSharing = participants.some(
    participant => participant.isLocal && !!participant.screen,
  );

  // Se escucha el cambio de estado y no el botón: la pantalla también se deja
  // de compartir desde el aviso del navegador o del sistema. Al salir de la
  // sala `status` deja de ser `connected` y no suena.
  const sharingRef = useRef(screenSharing);
  useEffect(() => {
    const previous = sharingRef.current;
    sharingRef.current = screenSharing;
    if (status !== 'connected' || previous === screenSharing) return;
    if (screenSharing) playScreenShareStart();
    else playScreenShareStop();
  }, [screenSharing, status, playScreenShareStart, playScreenShareStop]);

  // Otras personas que entran o salen de la sala suenan igual que uno mismo.
  // Hasta estar conectado solo se anota quién estaba, así no suena una vez por
  // cada uno al entrar.
  const remoteRef = useRef<Set<string>>(new Set());
  useEffect(() => {
    const previous = remoteRef.current;
    const current = new Set(
      participants
        .filter(participant => !participant.isLocal)
        .map(participant => participant.username),
    );
    remoteRef.current = current;
    if (status !== 'connected') return;
    if ([...current].some(username => !previous.has(username))) playVoiceJoin();
    else if ([...previous].some(username => !current.has(username)))
      playVoiceLeave();
  }, [participants, status, playVoiceJoin, playVoiceLeave]);

  /** Cerrar el selector sin elegir nada no es un error: se sigue en la sala como estaba. */
  const toggleScreenShare = useCallback(async () => {
    const connection = connectionRef.current;
    if (!connection || !room || screenSharePendingRef.current) return;
    screenSharePendingRef.current = true;
    setError(null);
    try {
      await connection.setScreenShareEnabled(!screenSharing);
    } catch (cause) {
      if (
        connectionRef.current === connection &&
        !(cause instanceof ScreenShareCancelledError)
      ) {
        setError({
          channelId: room.channelId,
          message: SCREEN_SHARE_ERROR_MESSAGE,
        });
      }
    } finally {
      screenSharePendingRef.current = false;
    }
  }, [room, screenSharing]);

  const setAudio = useCallback((audio: {muted: boolean; deafened: boolean}) => {
    const current = audioRef.current;
    audioRef.current = audio;
    const connection = connectionRef.current;
    if (!connection) return;
    if (current.muted !== audio.muted) void connection.setMuted(audio.muted);
    if (current.deafened !== audio.deafened)
      connection.setDeafened(audio.deafened);
  }, []);

  const toggleParticipantMute = useCallback((username: string) => {
    const connection = connectionRef.current;
    if (!connection) return;
    const next = new Set(mutedParticipantsRef.current);
    const muted = !next.has(username);
    if (muted) next.add(username);
    else next.delete(username);
    mutedParticipantsRef.current = next;
    connection.setParticipantMuted(username, muted);
    setMutedParticipants(next);
  }, []);

  const toggleScreenAudioMute = useCallback((username: string) => {
    const connection = connectionRef.current;
    if (!connection) return;
    const next = new Set(mutedScreensRef.current);
    const muted = !next.has(username);
    if (muted) next.add(username);
    else next.delete(username);
    mutedScreensRef.current = next;
    connection.setScreenAudioMuted(username, muted);
    setMutedScreens(next);
  }, []);

  const ownScreenAudioMuted = participants.some(
    participant => participant.isLocal && participant.screenAudioMuted,
  );
  const toggleOwnScreenAudio = useCallback(async () => {
    await connectionRef.current
      ?.setOwnScreenAudioMuted(!ownScreenAudioMuted)
      .catch(() => undefined);
  }, [ownScreenAudioMuted]);

  const visibleParticipants = useMemo(
    () =>
      participants.map(participant => ({
        ...participant,
        locallyMuted:
          !participant.isLocal && mutedParticipants.has(participant.username),
        screenLocallyMuted:
          !participant.isLocal && mutedScreens.has(participant.username),
      })),
    [participants, mutedParticipants, mutedScreens],
  );

  useEffect(
    () => () => {
      void connectionRef.current?.disconnect();
      connectionRef.current = null;
    },
    [],
  );

  return {
    available: voice !== null,
    status,
    room,
    participants: visibleParticipants,
    cameraOn,
    screenShareAvailable: canShareScreen && status === 'connected',
    screenSharing,
    error,
    join,
    leave,
    toggleCamera,
    toggleScreenShare,
    toggleParticipantMute,
    toggleScreenAudioMute,
    toggleOwnScreenAudio,
    setAudio,
  };
}

/** Lleva a la sala el micrófono y los auriculares de la barra de usuario, esté donde esté. */
export function useVoiceAudioSync(muted: boolean, deafened: boolean) {
  const {setAudio} = useVoiceSession();
  useEffect(() => {
    setAudio({muted, deafened});
  }, [setAudio, muted, deafened]);
}
