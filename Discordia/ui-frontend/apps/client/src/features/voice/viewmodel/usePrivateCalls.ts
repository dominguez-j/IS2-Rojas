import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';

import {ApiError} from '@discordia/api-client';

import {
  PrivateCallBlockedError,
  PrivateCallBusyError,
  PrivateCallUnavailableError,
  type PrivateCall,
  type PrivateCallAccess,
  type PrivateCallStatus,
  type VoiceAccess,
} from '../model/VoiceModel';
import {usePublicProfiles} from '../../../shared/profile/ProfileProvider';
import {useUiSoundLoop} from '../../../shared/hooks/useUiSound';
import type {VoiceDependencies} from './VoiceContext';
import type {IncomingCallPush} from '../model/IncomingCallPush';
import {
  PRIVATE_CALL_CONNECT_ERROR,
  type VoiceRoomTarget,
  type VoiceSession,
} from './useVoiceSession';
import {startPoller} from './voicePolling';

export type PrivateCallPhase = 'idle' | 'outgoing' | 'incoming' | 'active';

export interface PrivateCallPeer {
  conversationId: string;
  username: string;
  name: string;
}

type OpenCallPushResult =
  'opened' | 'unavailable' | 'failed' | 'busy' | 'cancelled';

export interface PrivateCallsState {
  available: boolean;
  phase: PrivateCallPhase;
  /** Llamada entrante que está sonando (solo cuando phase === 'incoming'). */
  incoming: PrivateCall | null;
  /** Llamada propia en curso: saliente sonando o ya activa. */
  current: PrivateCall | null;
  /** Aviso para mostrar en la conversación: rechazada, sin respuesta, finalizada, ocupado, error. */
  notice: {conversationId: string; message: string} | null;
  start: (peer: PrivateCallPeer, options: {video: boolean}) => Promise<void>;
  accept: (options: {video: boolean}) => Promise<void>;
  reject: () => Promise<void>;
  openFromPush: (
    intent: IncomingCallPush,
    mayJoin: boolean,
    isCurrent: () => boolean,
  ) => Promise<OpenCallPushResult>;
  hangUp: () => Promise<void>;
  dismissNotice: () => void;
  /** Deja un aviso en la conversación indicada sin iniciar nada, p. ej. para un borrador. */
  notify: (conversationId: string, message: string) => void;
}

/*
 * Los cambios de una llamada llegan como aviso `call-refresh` por el websocket de messaging
 * (ADR-015) y disparan la consulta al instante. Los intervalos de abajo son solo el respaldo
 * por si un aviso se pierde: cada consulta pasa por gateway, auth y Redis, así que son lentos.
 */

/**
 * Respaldo para descubrir una llamada entrante con la app visible. Corre para todo usuario
 * logueado. Con la app oculta no consulta: al volver consulta enseguida, y los avisos del
 * websocket siguen despertándolo.
 */
export const INCOMING_CALLS_POLL_MS = 30_000;
/** Respaldo para notar que la llamada entrante dejó de sonar (cortó, la atendió o venció). */
export const RINGING_CALL_POLL_MS = 10_000;
/**
 * Chequeo local de la llamada propia: mira si el otro sigue en la sala de LiveKit, sin red.
 * Al servidor se le pregunta cada tantos chequeos, o enseguida si llega un aviso.
 */
export const PRIVATE_CALL_POLL_MS = 2000;
/** Mientras suena la saliente, consulta al servidor cada 5 chequeos (10 s). */
export const OUTGOING_CALL_SERVER_CHECK_EVERY = 5;
/** Con la llamada activa, consulta al servidor cada 15 chequeos (30 s). */
export const ACTIVE_CALL_SERVER_CHECK_EVERY = 15;
/** Lo que suena una llamada antes de que voice-service la dé por perdida. */
export const RING_TIMEOUT_MS = 30_000;
/** Margen tras el vencimiento, para no consultar un instante antes de que el servidor la venza. */
export const RING_EXPIRY_MARGIN_MS = 1000;

type Wake = (now: () => void) => () => void;

/**
 * Despierta el sondeo cuando vence el timbre. El servidor marca la llamada como perdida recién
 * cuando alguien la consulta: esta consulta lo dispara a tiempo, y su aviso le llega al otro.
 * Si el reloj local está muy desfasado de `createdAt`, se cuenta el timbre entero desde ahora;
 * el sondeo de respaldo cubre igual el caso.
 */
export function ringExpiryWake(
  createdAt: string,
  nowMs: number = Date.now(),
): Wake {
  const elapsed = nowMs - Date.parse(createdAt);
  const remaining =
    Number.isFinite(elapsed) && elapsed >= 0 && elapsed <= RING_TIMEOUT_MS
      ? RING_TIMEOUT_MS - elapsed
      : RING_TIMEOUT_MS;
  return now => {
    const timer = setTimeout(now, remaining + RING_EXPIRY_MARGIN_MS);
    return () => clearTimeout(timer);
  };
}

/** Une varias fuentes de despertar en una sola. */
function combineWakes(...wakes: (Wake | undefined)[]): Wake | undefined {
  const present = wakes.filter((wake): wake is Wake => wake !== undefined);
  if (present.length === 0) return undefined;
  return now => {
    const unsubscribes = present.map(wake => wake(now));
    return () => unsubscribes.forEach(unsubscribe => unsubscribe());
  };
}

const ACCEPT_UNAVAILABLE_MESSAGE = 'La llamada ya no está disponible.';
const ACCEPT_ERROR_MESSAGE = 'No se pudo aceptar la llamada.';
const START_ERROR_MESSAGE = 'No se pudo iniciar la llamada.';
const ENDED_MESSAGE = 'La llamada finalizó.';

/** Aviso al intentar llamar a quien todavía no tiene una conversación en el servidor. */
export function draftCallMessage(name: string): string {
  return `Para llamar a ${name}, primero mandale un mensaje.`;
}

const IDLE_STATE: PrivateCallsState = {
  available: false,
  phase: 'idle',
  incoming: null,
  current: null,
  notice: null,
  start: async () => {},
  accept: async () => {},
  reject: async () => {},
  openFromPush: async () => 'unavailable',
  hangUp: async () => {},
  dismissNotice: () => {},
  notify: () => {},
};

export const PrivateCallsContext = createContext<PrivateCallsState>(IDLE_STATE);

/** Llamadas privadas 1:1 del usuario. Fuera de `VoiceProvider` no hay llamadas disponibles. */
export function usePrivateCalls(): PrivateCallsState {
  return useContext(PrivateCallsContext);
}

interface CallMachine {
  phase: PrivateCallPhase;
  incoming: PrivateCall | null;
  ongoing: PrivateCall | null;
}

const IDLE_MACHINE: CallMachine = {
  phase: 'idle',
  incoming: null,
  ongoing: null,
};

type Notice = PrivateCallsState['notice'];

function isTerminal(status: PrivateCallStatus): boolean {
  return status === 'REJECTED' || status === 'MISSED' || status === 'ENDED';
}

/** La llamada ya no existe: venció en Redis (10 min después de terminar) o nunca existió. */
function isGone(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404;
}

function startErrorMessage(error: unknown): string {
  return error instanceof PrivateCallBusyError ||
    error instanceof PrivateCallUnavailableError ||
    error instanceof PrivateCallBlockedError
    ? error.message
    : START_ERROR_MESSAGE;
}

function endedMessage(status: PrivateCallStatus, name: string): string {
  if (status === 'REJECTED') return `${name} rechazó la llamada.`;
  if (status === 'MISSED') return `${name} no respondió.`;
  return ENDED_MESSAGE;
}

/**
 * Estado de las llamadas privadas 1:1: detecta las entrantes por los avisos del websocket
 * (con un sondeo lento de respaldo) y lleva las salientes/aceptadas a la sala de voz de la sesión. La llamada vive en
 * el servidor; la sesión solo aporta la conexión de audio y video.
 */
export function usePrivateCallsState(
  voice: VoiceDependencies | null,
  session: VoiceSession,
  options: {
    incomingPollMs?: number;
    ringingPollMs?: number;
    callPollMs?: number;
  } = {},
): PrivateCallsState {
  const incomingPollMs = options.incomingPollMs ?? INCOMING_CALLS_POLL_MS;
  const ringingPollMs = options.ringingPollMs ?? RINGING_CALL_POLL_MS;
  const callPollMs = options.callPollMs ?? PRIVATE_CALL_POLL_MS;
  const callSignals = voice?.callSignals;
  // Un aviso del websocket adelanta la consulta del sondeo que esté corriendo.
  const wake = useMemo(
    () =>
      callSignals ? (now: () => void) => callSignals.subscribe(now) : undefined,
    [callSignals],
  );

  const [machine, setMachine] = useState<CallMachine>(IDLE_MACHINE);
  const [notice, setNotice] = useState<Notice>(null);
  const publicProfiles = usePublicProfiles();

  // Los callbacks async leen el estado vigente, no el de su render: así se descartan
  // respuestas de llamadas ya terminadas o de un componente desmontado.
  const machineRef = useRef(machine);
  const sessionRef = useRef(session);
  const mountedRef = useRef(false);
  const busyRef = useRef(false);
  const peerNameRef = useRef('');
  // Llamada cuya sala está conectada: si la sala se pierde o cambia, la llamada termina.
  const connectedCallRef = useRef<string | null>(null);
  // Llamadas entrantes ya rechazadas o cerradas, para que el sondeo no las vuelva a mostrar.
  const dismissedCallsRef = useRef(new Set<string>());
  const peerSeenRef = useRef(false);
  const peerMissingRef = useRef(false);

  const update = useCallback((next: CallMachine) => {
    machineRef.current = next;
    if (mountedRef.current) setMachine(next);
  }, []);

  // Si el corte no llega, el efecto que revisa la llamada en curso al montar la vuelve a cortar.
  const endCallQuietly = useCallback(
    (callId: string) => {
      void voice?.repository.endCall(callId).catch(() => undefined);
    },
    [voice],
  );

  const toIdle = useCallback(
    (next: Notice = null) => {
      connectedCallRef.current = null;
      peerSeenRef.current = false;
      peerMissingRef.current = false;
      update(IDLE_MACHINE);
      if (next && mountedRef.current) setNotice(next);
    },
    [update],
  );

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      // Cerrar la sesión con una llamada abierta no la deja colgada en el servidor.
      const callId = machineRef.current.ongoing?.callId;
      if (callId) endCallQuietly(callId);
    };
  }, [endCallQuietly]);

  useEffect(() => {
    sessionRef.current = session;
  });

  /**
   * Un participante remoto que sale de la sala no cuenta de inmediato: se da por
   * terminada la llamada solo si sigue ausente en el chequeo siguiente.
   */
  const peerLeft = useCallback((): boolean => {
    const remote = sessionRef.current.participants.some(
      participant => !participant.isLocal,
    );
    if (remote) {
      peerSeenRef.current = true;
      peerMissingRef.current = false;
      return false;
    }
    if (!peerSeenRef.current) return false;
    if (!peerMissingRef.current) {
      peerMissingRef.current = true;
      return false;
    }
    return true;
  }, []);

  const finishCall = useCallback(
    (call: PrivateCall, status: PrivateCallStatus) => {
      toIdle({
        conversationId: call.conversationId,
        message: endedMessage(status, peerNameRef.current),
      });
      void sessionRef.current.leave();
    },
    [toIdle],
  );

  /**
   * Entra a la sala de la llamada con el acceso ya obtenido. Si no conecta, la llamada
   * se corta en el servidor y se vuelve a inicio con el aviso.
   */
  const enterCallRoom = useCallback(
    async (
      call: PrivateCall,
      peer: {name: string; username: string},
      access: VoiceAccess,
      video: boolean,
    ) => {
      const target: VoiceRoomTarget = {
        serverId: '',
        channelId: `dm:${call.conversationId}`,
        channelName: peer.name,
        call: {
          callId: call.callId,
          conversationId: call.conversationId,
          peerUsername: peer.username,
        },
      };
      const connected = await sessionRef.current.join(target, {
        access: async () => access,
        camera: video,
      });
      if (
        !mountedRef.current ||
        machineRef.current.ongoing?.callId !== call.callId
      ) {
        // Se colgó o se desmontó mientras conectaba: no puede quedar nada abierto.
        if (connected) void sessionRef.current.leave();
        else endCallQuietly(call.callId);
        return;
      }
      if (!connected) {
        endCallQuietly(call.callId);
        toIdle({
          conversationId: call.conversationId,
          message: PRIVATE_CALL_CONNECT_ERROR,
        });
        return;
      }
      connectedCallRef.current = call.callId;
    },
    [endCallQuietly, toIdle],
  );

  const start = useCallback(
    async (peer: PrivateCallPeer, {video}: {video: boolean}) => {
      if (!voice || busyRef.current || machineRef.current.phase !== 'idle')
        return;
      busyRef.current = true;
      setNotice(null);
      try {
        let result: PrivateCallAccess;
        try {
          result = await voice.repository.startCall(peer.conversationId, video);
        } catch (error) {
          if (mountedRef.current) {
            setNotice({
              conversationId: peer.conversationId,
              message: startErrorMessage(error),
            });
          }
          return;
        }
        if (!mountedRef.current) {
          endCallQuietly(result.call.callId);
          return;
        }
        const name = peer.name || peer.username;
        peerNameRef.current = name;
        update({phase: 'outgoing', incoming: null, ongoing: result.call});
        await enterCallRoom(
          result.call,
          {name, username: peer.username},
          result.access,
          video,
        );
      } finally {
        busyRef.current = false;
      }
    },
    [voice, update, endCallQuietly, enterCallRoom],
  );

  const reject = useCallback(
    async (onError?: (error: unknown) => void) => {
      const incoming = machineRef.current.incoming;
      if (!voice || !incoming) return;
      dismissedCallsRef.current.add(incoming.callId);
      toIdle();
      // Si el rechazo no llega, voice-service da la llamada por perdida a los 30 s de sonar.
      await voice.repository
        .rejectCall(incoming.callId)
        .catch(error => onError?.(error));
    },
    [voice, toIdle],
  );

  const accept = useCallback(
    async ({video}: {video: boolean}, onError?: (error: unknown) => void) => {
      const incoming = machineRef.current.incoming;
      if (
        !voice ||
        !incoming ||
        busyRef.current ||
        machineRef.current.phase !== 'incoming'
      ) {
        return;
      }
      busyRef.current = true;
      setNotice(null);
      try {
        let result: PrivateCallAccess;
        try {
          result = await voice.repository.acceptCall(incoming.callId);
        } catch (error) {
          onError?.(error);
          if (
            mountedRef.current &&
            machineRef.current.incoming?.callId === incoming.callId
          ) {
            const notRinging =
              error instanceof ApiError && error.status === 409;
            if (notRinging) dismissedCallsRef.current.add(incoming.callId);
            toIdle({
              conversationId: incoming.conversationId,
              message: notRinging
                ? ACCEPT_UNAVAILABLE_MESSAGE
                : ACCEPT_ERROR_MESSAGE,
            });
          }
          return;
        }
        dismissedCallsRef.current.add(incoming.callId);
        if (
          !mountedRef.current ||
          machineRef.current.incoming?.callId !== incoming.callId
        ) {
          endCallQuietly(result.call.callId);
          return;
        }
        // El modal de llamada entrante ya pidió el perfil de quien llama: se usa su alias para la
        // barra "Volver a la llamada con …" y el aviso de fin, como en las llamadas salientes.
        const callerName =
          publicProfiles
            ?.summaryFor(incoming.caller.toLowerCase())
            .store.value.value?.alias?.trim() || incoming.caller;
        peerNameRef.current = callerName;
        update({phase: 'active', incoming: null, ongoing: result.call});
        await enterCallRoom(
          result.call,
          {name: callerName, username: incoming.caller},
          result.access,
          video,
        );
      } finally {
        busyRef.current = false;
      }
    },
    [voice, update, toIdle, endCallQuietly, enterCallRoom, publicProfiles],
  );

  const openFromPush = useCallback<PrivateCallsState['openFromPush']>(
    async (intent, mayJoin, isCurrent) => {
      if (!voice || intent.expiresAt <= Date.now()) return 'unavailable';
      let call: PrivateCall;
      try {
        call = await voice.repository.getCall(intent.callId);
      } catch (error) {
        return isGone(error) ? 'unavailable' : 'failed';
      }
      if (!mountedRef.current || !isCurrent()) return 'cancelled';
      if (
        intent.expiresAt <= Date.now() ||
        call.callId !== intent.callId ||
        call.callee.toLowerCase() !== intent.recipient ||
        call.status !== 'RINGING' ||
        dismissedCallsRef.current.has(intent.callId)
      )
        return 'unavailable';

      const current = machineRef.current;
      if (
        busyRef.current ||
        current.ongoing ||
        (current.incoming && current.incoming.callId !== call.callId)
      )
        return 'busy';

      update({phase: 'incoming', incoming: call, ongoing: null});
      let result: OpenCallPushResult = 'opened';
      const onError = (error: unknown) => {
        result =
          isGone(error) || (error instanceof ApiError && error.status === 409)
            ? 'unavailable'
            : 'failed';
      };
      if (intent.action === 'reject') await reject(onError);
      if (intent.action === 'join' && mayJoin)
        await accept({video: false}, onError);
      return result;
    },
    [voice, update, accept, reject],
  );

  const hangUp = useCallback(async () => {
    const {phase, ongoing} = machineRef.current;
    if (phase === 'incoming') {
      await reject();
      return;
    }
    if (!ongoing) return;
    toIdle();
    // Solo `leave` termina la llamada si la sala conectada es la suya; si no, se termina directo.
    if (sessionRef.current.room?.call?.callId === ongoing.callId) {
      await sessionRef.current.leave();
    } else {
      endCallQuietly(ongoing.callId);
    }
  }, [reject, toIdle, endCallQuietly]);

  const dismissNotice = useCallback(() => setNotice(null), []);

  const notify = useCallback((conversationId: string, message: string) => {
    setNotice({conversationId, message});
  }, []);

  const phase = machine.phase;
  const incomingId = machine.incoming?.callId ?? null;
  // Suena mientras te llaman y, mientras llamás, el tono de espera.
  useUiSoundLoop('callIncoming', phase === 'incoming');
  useUiSoundLoop('callOutgoing', phase === 'outgoing');
  const currentId = machine.ongoing?.callId ?? null;

  // Una llamada en curso de una carga anterior no tiene sala: se cierra para no dejarla colgada.
  // La excepción es una llamada que le está sonando a este usuario: esa la muestra el sondeo.
  useEffect(() => {
    if (!voice) return;
    let active = true;
    voice.repository
      .currentCall()
      .then(async call => {
        if (
          !active ||
          !call ||
          machineRef.current.ongoing?.callId === call.callId
        )
          return;
        if (call.status === 'RINGING') {
          const incoming = await voice.repository.incomingCalls();
          if (incoming.some(ringing => ringing.callId === call.callId)) return;
        }
        if (active) endCallQuietly(call.callId);
      })
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [voice, endCallQuietly]);

  // Sondeo de llamadas entrantes: solo mientras no hay una llamada propia. Los errores no se
  // tragan: espacian la próxima consulta para no insistir contra un backend caído.
  useEffect(() => {
    if (!voice || phase !== 'idle') return;
    let active = true;
    const stop = startPoller({
      intervalMs: incomingPollMs,
      hiddenIntervalMs: null,
      immediate: true,
      wake,
      poll: async () => {
        const calls = await voice.repository.incomingCalls();
        if (!active || busyRef.current || machineRef.current.phase !== 'idle')
          return 'continue';
        const next = calls.find(
          call => !dismissedCallsRef.current.has(call.callId),
        );
        if (!next) return 'continue';
        update({phase: 'incoming', incoming: next, ongoing: null});
        return 'stop';
      },
    });
    return () => {
      active = false;
      stop();
    };
  }, [voice, phase, incomingPollMs, wake, update]);

  // Mientras suena, se revisa que siga sonando: si el llamante cortó o venció, se avisa.
  // Las respuestas que llegan durante un accept se ignoran: el servidor ya la marca activa.
  useEffect(() => {
    if (!voice || phase !== 'incoming' || !incomingId) return;
    let active = true;
    const missedNotice = (conversationId: string, caller: string) => ({
      conversationId,
      message: `Llamada perdida de ${caller}.`,
    });
    const ringing = machineRef.current.incoming;
    const stop = startPoller({
      intervalMs: ringingPollMs,
      wake: combineWakes(
        wake,
        ringing ? ringExpiryWake(ringing.createdAt) : undefined,
      ),
      poll: async () => {
        let call: PrivateCall;
        try {
          call = await voice.repository.getCall(incomingId);
        } catch (error) {
          if (!isGone(error)) throw error;
          // La llamada ya no existe: sin este corte el sondeo seguiría para siempre.
          const incoming = machineRef.current.incoming;
          if (active && !busyRef.current && incoming?.callId === incomingId) {
            dismissedCallsRef.current.add(incomingId);
            toIdle(missedNotice(incoming.conversationId, incoming.caller));
          }
          return 'stop';
        }
        const incoming = machineRef.current.incoming;
        if (
          !active ||
          busyRef.current ||
          !incoming ||
          incoming.callId !== incomingId
        ) {
          return 'continue';
        }
        if (call.status === 'RINGING') return 'continue';
        dismissedCallsRef.current.add(incomingId);
        const missed = call.status === 'MISSED' || call.status === 'ENDED';
        toIdle(
          missed ? missedNotice(call.conversationId, incoming.caller) : null,
        );
        return 'stop';
      },
    });
    return () => {
      active = false;
      stop();
    };
  }, [voice, phase, incomingId, ringingPollMs, wake, toIdle]);

  // Mientras la llamada propia está sonando o activa: seguir su estado y al peer en la sala.
  // Sigue corriendo con la app oculta: una llamada en curso no puede quedar sin detectar su fin.
  useEffect(() => {
    if (!voice || !currentId || (phase !== 'outgoing' && phase !== 'active'))
      return;
    let active = true;
    let checks = 0;
    // Un aviso pide consultar al servidor en el próximo chequeo, sin esperar a que toque.
    let signaled = false;
    // Mientras la saliente suena, también se consulta justo al vencer el timbre.
    const ringing = phase === 'outgoing' ? machineRef.current.ongoing : null;
    const serverWake = combineWakes(
      wake,
      ringing ? ringExpiryWake(ringing.createdAt) : undefined,
    );
    const stop = startPoller({
      intervalMs: callPollMs,
      wake:
        serverWake &&
        (now =>
          serverWake(() => {
            signaled = true;
            now();
          })),
      poll: async () => {
        const ongoing = machineRef.current.ongoing;
        if (!active || !ongoing || ongoing.callId !== currentId) return 'stop';
        const inCall = machineRef.current.phase === 'active';
        if (inCall && peerLeft()) {
          finishCall(ongoing, 'ENDED');
          return 'stop';
        }
        checks += 1;
        const every = inCall
          ? ACTIVE_CALL_SERVER_CHECK_EVERY
          : OUTGOING_CALL_SERVER_CHECK_EVERY;
        if (!signaled && checks % every !== 0) return 'continue';
        signaled = false;
        let call: PrivateCall;
        try {
          call = await voice.repository.getCall(currentId);
        } catch (error) {
          if (!isGone(error)) throw error;
          if (active && machineRef.current.ongoing?.callId === currentId) {
            finishCall(ongoing, 'ENDED');
          }
          return 'stop';
        }
        const latest = machineRef.current.ongoing;
        if (!active || latest?.callId !== currentId) return 'stop';
        if (isTerminal(call.status)) {
          finishCall(call, call.status);
          return 'stop';
        }
        if (
          call.status === 'ACTIVE' &&
          machineRef.current.phase === 'outgoing'
        ) {
          update({...machineRef.current, phase: 'active'});
        }
        return 'continue';
      },
    });
    return () => {
      active = false;
      stop();
    };
  }, [voice, phase, currentId, callPollMs, wake, update, peerLeft, finishCall]);

  // Si la sala deja de ser la de la llamada (colgó desde la barra o entró a otro canal), termina.
  const roomCallId = session.room?.call?.callId ?? null;
  useEffect(() => {
    const connected = connectedCallRef.current;
    if (!connected || roomCallId === connected) return;
    connectedCallRef.current = null;
    if (machineRef.current.ongoing?.callId !== connected) return;
    endCallQuietly(connected);
    toIdle();
  }, [roomCallId, endCallQuietly, toIdle]);

  return useMemo<PrivateCallsState>(
    () => ({
      available: voice !== null,
      phase: machine.phase,
      incoming: machine.incoming,
      current: machine.ongoing,
      notice,
      start,
      accept,
      reject,
      openFromPush,
      hangUp,
      dismissNotice,
      notify,
    }),
    [
      voice,
      machine,
      notice,
      start,
      accept,
      reject,
      openFromPush,
      hangUp,
      dismissNotice,
      notify,
    ],
  );
}
