import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useRef,
  type ReactNode,
} from 'react';
import {computed, signal} from '@preact/signals-react';
import {AppState, Platform} from 'react-native';

import {ThumbnailReconciliation} from '../../features/profile/model/ThumbnailReconciliation';
import {PeriodicEventDispatcher} from './application/PeriodicEventDispatcher';
import {systemRealtimeScheduler} from './data/systemRealtimeScheduler';

import {ServerInterestController} from './application/ServerInterestController';
import {PresenceDirectory} from './application/PresenceDirectory';
import type {MessagingSocket} from '../../features/server/data/MessagingSocket';
import type {PresenceStatus} from '@discordia/contracts';
import type {ReactiveMessagingSocket} from './data/ReactiveMessagingSocket';
import type {RealtimeEventSource} from './model/RealtimeEventSource';
import type {
  RealtimeCommandDispatcher,
  RealtimeCommandRuntime,
} from './model/RealtimeCommand';

export type RealtimeSession = Readonly<{
  source: RealtimeEventSource;
  messagingSocket: MessagingSocket;
  commands: RealtimeCommandDispatcher | null;
  serverInterest: ServerInterestController;
  thumbnails: ThumbnailReconciliation | null;
  presence: PresenceDirectory;
}>;

type RuntimeFactory = () => ReactiveMessagingSocket;
type PipelineFactory = (source: RealtimeEventSource) => RealtimeCommandRuntime;
const Context = createContext<RealtimeSession | null>(null);

function startPeriodicWork(
  serverInterest: ServerInterestController,
  thumbnails: ThumbnailReconciliation | null,
): () => void {
  const dispatcher = new PeriodicEventDispatcher(systemRealtimeScheduler, () =>
    serverInterest.retry(),
  );
  const update = (active: boolean) => {
    thumbnails?.setActive(active);
    if (active) dispatcher.start();
    else dispatcher.stop();
  };

  if (Platform.OS === 'web' && typeof document !== 'undefined') {
    const onVisibility = () => update(document.visibilityState !== 'hidden');
    onVisibility();
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      dispatcher.stop();
    };
  }

  update(
    AppState.currentState !== 'background' &&
      AppState.currentState !== 'inactive',
  );
  const subscription = AppState.addEventListener('change', state =>
    update(state === 'active'),
  );
  return () => {
    subscription.remove();
    dispatcher.stop();
  };
}

function isWebReload(): boolean {
  if (Platform.OS !== 'web' || typeof performance === 'undefined') return false;
  const entry = performance.getEntriesByType?.('navigation')[0];
  return Boolean(entry && 'type' in entry && entry.type === 'reload');
}

/** Estado canónico del recurso; Signals publica su alta/baja sin otra copia React. */
class SessionResource {
  private readonly current = signal<RealtimeSession | null>(null);
  readonly session = computed(() => this.current.value);
  constructor(
    private readonly createRuntime: RuntimeFactory,
    private readonly createPipeline?: PipelineFactory,
    private readonly ownUsername?: string,
  ) {}

  mount(): () => void {
    const source = this.createRuntime();
    let commands: RealtimeCommandRuntime | undefined;
    try {
      commands = this.createPipeline?.(source);
      commands?.start();
      source.start();
    } catch (error) {
      commands?.dispose();
      source.dispose();
      throw error;
    }
    const serverInterest = new ServerInterestController(
      source,
      source.messagingSocket,
    );
    const thumbnails = commands
      ? new ThumbnailReconciliation(commands, systemRealtimeScheduler, {
          owner: this.ownUsername,
          refreshOnFirstRetain: isWebReload(),
        })
      : null;
    const presence = new PresenceDirectory(source, usernames =>
      source.messagingSocket.queryPresence(usernames),
    );
    const stopPeriodicWork = startPeriodicWork(serverInterest, thumbnails);
    this.current.value = Object.freeze({
      source,
      messagingSocket: source.messagingSocket,
      commands: commands ?? null,
      serverInterest,
      thumbnails,
      presence,
    });
    return () => {
      this.current.value = null;
      presence.dispose();
      stopPeriodicWork();
      thumbnails?.dispose();
      serverInterest.dispose();
      commands?.dispose();
      source.dispose();
    };
  }
}

/** Una factory de sesión, un recurso activo; StrictMode recrea el runtime tras cleanup. */
export function RealtimeProvider({
  createRuntime,
  createPipeline,
  ownUsername,
  children,
}: {
  createRuntime: RuntimeFactory;
  createPipeline?: PipelineFactory;
  ownUsername?: string;
  children: ReactNode;
}) {
  const resource = useMemo(
    () => new SessionResource(createRuntime, createPipeline, ownUsername),
    [createRuntime, createPipeline, ownUsername],
  );
  const session = resource.session.value;
  useEffect(() => resource.mount(), [resource]);
  if (!session) return null;
  return <Context.Provider value={session}>{children}</Context.Provider>;
}

export function useRealtimeSession(): RealtimeSession {
  const session = useContext(Context);
  if (!session)
    throw new Error(
      'El realtime requiere una sesión autenticada con RealtimeProvider.',
    );
  return session;
}

export function useMessagingSocket(): MessagingSocket {
  return useRealtimeSession().messagingSocket;
}

/** Conserva referencias de los usuarios mientras la superficie que los presenta siga montada. */
export function useThumbnailInterest(
  usernames: readonly (string | null | undefined)[],
): void {
  const reconciliation = useContext(Context)?.thumbnails;
  const key = [
    ...new Set(
      usernames
        .filter((name): name is string => Boolean(name))
        .map(name => name.toLowerCase()),
    ),
  ]
    .sort()
    .join('|');
  const retained = useRef<{
    owner: ThumbnailReconciliation;
    releases: Map<string, () => void>;
  } | null>(null);

  useEffect(() => {
    if (!reconciliation) return;
    const state = {
      owner: reconciliation,
      releases: new Map<string, () => void>(),
    };
    retained.current = state;
    return () => {
      for (const release of state.releases.values()) release();
      retained.current = null;
    };
  }, [reconciliation]);

  useEffect(() => {
    const state = retained.current;
    if (!state || state.owner !== reconciliation) return;
    const names = new Set(key ? key.split('|') : []);
    for (const [name, release] of state.releases) {
      if (names.has(name)) continue;
      release();
      state.releases.delete(name);
    }
    for (const name of names) {
      if (!state.releases.has(name))
        state.releases.set(name, state.owner.retain([name]));
    }
  }, [key, reconciliation]);
}

const NO_PRESENCE: ReadonlyMap<string, PresenceStatus> = new Map();

/**
 * Estado de actividad de los usuarios que presenta la vista, mientras siga montada. Sin sesión
 * realtime (o antes de la primera respuesta) no hay datos y la vista usa el estado del perfil.
 */
export function usePresenceStatuses(
  usernames: readonly (string | null | undefined)[],
): ReadonlyMap<string, PresenceStatus> {
  const presence = useContext(Context)?.presence;
  const key = [
    ...new Set(
      usernames
        .filter((name): name is string => Boolean(name))
        .map(name => name.toLowerCase()),
    ),
  ]
    .sort()
    .join('|');

  useEffect(() => {
    if (!presence || !key) return;
    return presence.retain(key.split('|'));
  }, [presence, key]);

  return presence ? presence.statuses.value : NO_PRESENCE;
}
