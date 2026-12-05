import type {
  PrivateCall,
  PrivateCallAccess,
  VoiceAccess,
  VoiceConnection,
  VoiceParticipant,
  VoiceParticipantsByChannel,
  VoiceRepository,
} from '../model/VoiceModel';
import type {PrivateCallsState} from '../viewmodel/usePrivateCalls';
import type {VoiceSession} from '../viewmodel/useVoiceSession';

const ACCESS: VoiceAccess = {url: 'wss://livekit.test', token: 'token'};

/** Estado de llamadas privadas para renderizar bajo `PrivateCallsContext.Provider`. */
export function fakePrivateCallsState(
  overrides: Partial<PrivateCallsState> = {},
): PrivateCallsState {
  return {
    available: true,
    phase: 'idle',
    incoming: null,
    current: null,
    notice: null,
    start: jest.fn(async () => {}),
    accept: jest.fn(async () => {}),
    reject: jest.fn(async () => {}),
    openFromPush: jest.fn(async () => 'unavailable' as const),
    hangUp: jest.fn(async () => {}),
    dismissNotice: jest.fn(),
    notify: jest.fn(),
    ...overrides,
  };
}

/** Sesión de voz para renderizar bajo `VoiceSessionContext.Provider`; sin sala por defecto. */
export function fakeVoiceSession(
  overrides: Partial<VoiceSession> = {},
): VoiceSession {
  return {
    available: true,
    status: 'idle',
    room: null,
    participants: [],
    cameraOn: false,
    screenShareAvailable: false,
    screenSharing: false,
    error: null,
    join: jest.fn(async () => true),
    leave: jest.fn(async () => {}),
    toggleCamera: jest.fn(async () => {}),
    toggleScreenShare: jest.fn(async () => {}),
    toggleParticipantMute: jest.fn(),
    toggleScreenAudioMute: jest.fn(),
    toggleOwnScreenAudio: jest.fn(async () => {}),
    setAudio: jest.fn(),
    ...overrides,
  };
}

/** Llamada privada de prueba; por defecto está sonando (RINGING). */
export function fakePrivateCall(
  overrides: Partial<PrivateCall> = {},
): PrivateCall {
  return {
    callId: 'call-1',
    conversationId: 'dm-1',
    caller: 'ana',
    callee: 'nico',
    status: 'RINGING',
    video: false,
    createdAt: '2026-11-13T12:00:00.000Z',
    ...overrides,
  };
}

function fakeCallAccess(call: PrivateCall): PrivateCallAccess {
  return {call, access: ACCESS};
}

export class FakeVoiceConnection implements VoiceConnection {
  connect = jest.fn(
    async (
      _access: VoiceAccess,
      options: {muted: boolean; deafened: boolean},
    ) => {
      this.participantsListener([
        {username: 'nico', muted: options.muted, isLocal: true},
        ...this.others,
      ]);
    },
  );
  disconnect = jest.fn(async () => {});
  setMuted = jest.fn(async (_muted: boolean) => {});
  setDeafened = jest.fn((_deafened: boolean) => {});
  setParticipantMuted = jest.fn((_username: string, _muted: boolean) => {});
  setScreenAudioMuted = jest.fn((_username: string, _muted: boolean) => {});
  setCameraEnabled = jest.fn(async (_enabled: boolean) => {});
  canShareScreen = jest.fn(() => true);
  setScreenShareEnabled = jest.fn(async (_enabled: boolean) => {});
  setOwnScreenAudioMuted = jest.fn(async (_muted: boolean) => {});

  private participantsListener: (participants: VoiceParticipant[]) => void =
    () => {};
  private disconnectedListener: () => void = () => {};

  constructor(private readonly others: VoiceParticipant[] = []) {}

  onParticipantsChanged(listener: (participants: VoiceParticipant[]) => void) {
    this.participantsListener = listener;
  }

  onDisconnected(listener: () => void) {
    this.disconnectedListener = listener;
  }

  /** Simula un cambio en la sala, p. ej. alguien que prende la cámara. */
  emitParticipants(participants: VoiceParticipant[]) {
    this.participantsListener(participants);
  }

  /** Simula que la sala se cae sin que el usuario haya salido. */
  dropConnection() {
    this.disconnectedListener();
  }
}

/** Primera conexión creada por el test; falla con un mensaje claro si nunca se creó ninguna. */
export function firstConnection(
  connections: FakeVoiceConnection[],
): FakeVoiceConnection {
  const [connection] = connections;
  if (!connection) throw new Error('No se creó ninguna conexión de voz.');
  return connection;
}

export function fakeVoiceRepository(
  overrides: Partial<VoiceRepository> = {},
): jest.Mocked<VoiceRepository> {
  return {
    join: jest.fn(async () => ACCESS),
    participants: jest.fn(
      async (): Promise<VoiceParticipantsByChannel> => ({}),
    ),
    startCall: jest.fn(async () => fakeCallAccess(fakePrivateCall())),
    incomingCalls: jest.fn(async (): Promise<PrivateCall[]> => []),
    currentCall: jest.fn(async (): Promise<PrivateCall | null> => null),
    getCall: jest.fn(async (callId: string) => fakePrivateCall({callId})),
    acceptCall: jest.fn(async () =>
      fakeCallAccess(fakePrivateCall({status: 'ACTIVE'})),
    ),
    rejectCall: jest.fn(async () => fakePrivateCall({status: 'REJECTED'})),
    endCall: jest.fn(async () => fakePrivateCall({status: 'ENDED'})),
    ...overrides,
  } as jest.Mocked<VoiceRepository>;
}
