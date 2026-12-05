import {ApiError} from '@discordia/api-client';
import {act, renderHook} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import {
  PrivateCallBusyError,
  type CallSignals,
  type PrivateCall,
  type PrivateCallAccess,
  type VoiceRepository,
} from '../model/VoiceModel';
import {VoiceProvider} from '../view/VoiceProvider';
import {
  PRIVATE_CALL_CONNECT_ERROR,
  useVoiceSession,
} from '../viewmodel/useVoiceSession';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import {
  ACTIVE_CALL_SERVER_CHECK_EVERY,
  draftCallMessage,
  INCOMING_CALLS_POLL_MS,
  OUTGOING_CALL_SERVER_CHECK_EVERY,
  PRIVATE_CALL_POLL_MS,
  RING_EXPIRY_MARGIN_MS,
  RING_TIMEOUT_MS,
  RINGING_CALL_POLL_MS,
  ringExpiryWake,
  usePrivateCalls,
} from '../viewmodel/usePrivateCalls';
import {
  FakeVoiceConnection,
  fakePrivateCall,
  fakeVoiceRepository,
  firstConnection,
} from './fakes';
import {useUiSoundLoop} from '../../../shared/hooks/useUiSound';

jest.mock('../../../shared/hooks/useUiSound', () => ({
  useUiSound: () => jest.fn(),
  useUiSoundLoop: jest.fn(),
}));

/** Si el tono de esa llamada está sonando en el último render. */
function isRinging(sound: 'callIncoming' | 'callOutgoing') {
  const calls = jest
    .mocked(useUiSoundLoop)
    .mock.calls.filter(([name]) => name === sound);
  return calls[calls.length - 1]?.[1] ?? false;
}

const PEER = {conversationId: 'dm-1', username: 'ana', name: 'Ana'};
const ACCESS = {url: 'wss://dm.test', token: 'dm-token'};

/** La primera consulta no trae llamadas; desde el siguiente sondeo la llamada está sonando. */
function incomingAfterFirstPoll(call: PrivateCall) {
  return jest.fn().mockResolvedValueOnce([]).mockResolvedValue([call]);
}

/** Avisos de llamadas controlados por el test, como los que llegan por el websocket. */
function fakeCallSignals() {
  const listeners = new Set<() => void>();
  return {
    signals: {
      subscribe: (listener: () => void) => {
        listeners.add(listener);
        return () => {
          listeners.delete(listener);
        };
      },
    },
    emit: async () => {
      await act(async () => {
        for (const listener of [...listeners]) listener();
      });
    },
  };
}

async function setup({
  repository = fakeVoiceRepository(),
  configure = () => {},
  callSignals,
}: {
  repository?: VoiceRepository;
  callSignals?: CallSignals;
  /** Se llama con cada conexión nueva, antes de que el test la use. */
  configure?: (connection: FakeVoiceConnection) => void;
} = {}) {
  const connections: FakeVoiceConnection[] = [];
  const createConnection = () => {
    const connection = new FakeVoiceConnection();
    configure(connection);
    connections.push(connection);
    return connection;
  };
  const wrapper = ({children}: {children: ReactNode}) => (
    <VoiceProvider
      repository={repository}
      createConnection={createConnection}
      callSignals={callSignals}>
      {children}
    </VoiceProvider>
  );
  const view = await renderHook(() => usePrivateCalls(), {wrapper});
  return {repository, connections, ...view};
}

/** Avanza los timers y deja correr las promesas que disparen. */
async function advance(ms: number) {
  await act(async () => {
    jest.advanceTimersByTime(ms);
  });
}

/**
 * Avanza de a un chequeo local por vez: cada uno se programa recién cuando termina el anterior.
 * Con la saliente sonando, OUTGOING_CALL_SERVER_CHECK_EVERY chequeos llegan a una consulta.
 */
async function advanceChecks(count: number) {
  for (let i = 0; i < count; i += 1) await advance(PRIVATE_CALL_POLL_MS);
}

describe('usePrivateCalls', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  it('sin VoiceProvider no hay llamadas disponibles', async () => {
    const {result} = await renderHook(() => usePrivateCalls());

    expect(result.current.available).toBe(false);
    expect(result.current.phase).toBe('idle');
  });

  describe('acciones desde push', () => {
    function intent(action: 'open' | 'join' | 'reject') {
      return {
        action,
        callId: 'call-1',
        recipient: 'nico',
        environment: 'production',
        expiresAt: Date.now() + 30_000,
      };
    }

    it('abre el modal de llamada al unirse sin permiso de micrófono', async () => {
      const call = fakePrivateCall();
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => call),
      });
      const {result} = await setup({repository});
      await act(async () => {
        expect(
          await result.current.openFromPush(intent('join'), false, () => true),
        ).toBe('opened');
      });
      expect(repository.getCall).toHaveBeenCalledWith(call.callId);
      expect(repository.acceptCall).not.toHaveBeenCalled();
      expect(result.current.incoming).toEqual(call);
    });

    it('se une con audio aunque la llamada se haya iniciado con video', async () => {
      const call = fakePrivateCall({video: true});
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => call),
        acceptCall: jest.fn(async (): Promise<PrivateCallAccess> => ({
          call: {...call, status: 'ACTIVE'},
          access: ACCESS,
        })),
      });
      const {result, connections} = await setup({repository});
      await act(async () => {
        expect(
          await result.current.openFromPush(intent('join'), true, () => true),
        ).toBe('opened');
      });
      expect(repository.acceptCall).toHaveBeenCalledWith(call.callId);
      expect(firstConnection(connections).connect).toHaveBeenCalledTimes(1);
      expect(
        firstConnection(connections).setCameraEnabled,
      ).not.toHaveBeenCalledWith(true);
    });

    it('rechaza únicamente la llamada vigente indicada por el aviso', async () => {
      const call = fakePrivateCall();
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => call),
      });
      const {result} = await setup({repository});
      await act(async () => {
        expect(
          await result.current.openFromPush(
            intent('reject'),
            false,
            () => true,
          ),
        ).toBe('opened');
      });
      expect(repository.rejectCall).toHaveBeenCalledWith(call.callId);
      expect(result.current.incoming).toBeNull();
    });

    it('omite llamadas vencidas, contestadas o dirigidas a otra cuenta', async () => {
      const getCall = jest
        .fn()
        .mockResolvedValueOnce(fakePrivateCall({status: 'ACTIVE'}))
        .mockResolvedValueOnce(fakePrivateCall({callee: 'ana'}));
      const repository = fakeVoiceRepository({getCall});
      const {result} = await setup({repository});
      await act(async () => {
        expect(
          await result.current.openFromPush(
            {...intent('join'), expiresAt: Date.now()},
            true,
            () => true,
          ),
        ).toBe('unavailable');
        expect(
          await result.current.openFromPush(intent('join'), true, () => true),
        ).toBe('unavailable');
        expect(
          await result.current.openFromPush(
            intent('reject'),
            false,
            () => true,
          ),
        ).toBe('unavailable');
      });
      expect(getCall).toHaveBeenCalledTimes(2);
      expect(repository.acceptCall).not.toHaveBeenCalled();
      expect(repository.rejectCall).not.toHaveBeenCalled();
    });
  });

  describe('al entrar', () => {
    it('termina la llamada que quedó abierta de una carga anterior', async () => {
      const repository = fakeVoiceRepository({
        currentCall: jest.fn(async () =>
          fakePrivateCall({callId: 'old-1', status: 'ACTIVE'}),
        ),
      });

      await setup({repository});
      await act(async () => {});

      expect(repository.endCall).toHaveBeenCalledWith('old-1');
    });

    it('no corta una llamada que le está sonando al usuario', async () => {
      const ringing = fakePrivateCall({callId: 'ring-1', status: 'RINGING'});
      const repository = fakeVoiceRepository({
        currentCall: jest.fn(async () => ringing),
        incomingCalls: jest.fn(async () => [ringing]),
      });

      await setup({repository});
      await act(async () => {});

      expect(repository.endCall).not.toHaveBeenCalled();
    });
  });

  describe('vencimiento del timbre', () => {
    const CREATED = Date.parse('2026-11-16T22:00:00.000Z');

    function firesAfter(createdAt: string, nowMs: number): number {
      const now = jest.fn();
      ringExpiryWake(createdAt, nowMs)(now);
      const before = Date.now();
      let elapsed = 0;
      while (!now.mock.calls.length && elapsed < 120_000) {
        jest.advanceTimersByTime(500);
        elapsed += 500;
      }
      expect(Date.now() - before).toBe(elapsed);
      return elapsed;
    }

    it('consulta cuando vence el timbre, contado desde createdAt', () => {
      const createdAt = new Date(CREATED).toISOString();

      expect(firesAfter(createdAt, CREATED + 10_000)).toBe(
        RING_TIMEOUT_MS - 10_000 + RING_EXPIRY_MARGIN_MS,
      );
    });

    it('con el reloj local desfasado cuenta el timbre entero desde ahora', () => {
      const createdAt = new Date(CREATED).toISOString();

      expect(firesAfter(createdAt, CREATED - 60_000)).toBe(
        RING_TIMEOUT_MS + RING_EXPIRY_MARGIN_MS,
      );
      expect(firesAfter(createdAt, CREATED + 120_000)).toBe(
        RING_TIMEOUT_MS + RING_EXPIRY_MARGIN_MS,
      );
    });

    it('una entrante descubierta tarde se cierra al vencer el timbre, no al próximo chequeo', async () => {
      jest.setSystemTime(CREATED + 25_000);
      const call = fakePrivateCall({
        callId: 'call-9',
        caller: 'ana',
        createdAt: new Date(CREATED).toISOString(),
      });
      const repository = fakeVoiceRepository({
        incomingCalls: jest.fn(async () => [call]),
        getCall: jest.fn(async () =>
          fakePrivateCall({callId: 'call-9', status: 'MISSED'}),
        ),
      });
      const {result} = await setup({repository});
      await act(async () => {});
      expect(result.current.phase).toBe('incoming');

      await advance(5000);
      expect(repository.getCall).not.toHaveBeenCalled();
      await advance(RING_EXPIRY_MARGIN_MS);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Llamada perdida de ana.',
      });
    });

    it('la saliente avisa que no respondió al vencer el timbre', async () => {
      jest.setSystemTime(CREATED + 25_000);
      const ringing = fakePrivateCall({
        createdAt: new Date(CREATED).toISOString(),
      });
      const repository = fakeVoiceRepository({
        startCall: jest.fn(async () => ({call: ringing, access: ACCESS})),
        getCall: jest.fn(async () => fakePrivateCall({status: 'MISSED'})),
      });
      const {result} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await advanceChecks(3);

      expect(repository.getCall).toHaveBeenCalledTimes(1);
      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Ana no respondió.',
      });
    });
  });

  describe('con avisos del websocket', () => {
    it('una llamada entrante aparece con el aviso, sin esperar al sondeo', async () => {
      const call = fakePrivateCall({callId: 'call-9', caller: 'ana'});
      const repository = fakeVoiceRepository({
        incomingCalls: jest
          .fn()
          .mockResolvedValueOnce([])
          .mockResolvedValue([call]),
      });
      const {signals, emit} = fakeCallSignals();
      const {result} = await setup({repository, callSignals: signals});
      await act(async () => {});
      expect(result.current.phase).toBe('idle');

      await emit();

      expect(result.current.phase).toBe('incoming');
      expect(repository.incomingCalls).toHaveBeenCalledTimes(2);
    });

    it('sin avisos no consulta más que el sondeo de respaldo', async () => {
      const repository = fakeVoiceRepository({
        incomingCalls: jest.fn(async () => []),
      });
      const {signals} = fakeCallSignals();
      await setup({repository, callSignals: signals});
      await act(async () => {});

      await advance(INCOMING_CALLS_POLL_MS - 1);
      expect(repository.incomingCalls).toHaveBeenCalledTimes(1);
      await advance(1);
      expect(repository.incomingCalls).toHaveBeenCalledTimes(2);
    });

    it('si el llamante corta, el aviso cierra la entrante enseguida', async () => {
      const call = fakePrivateCall({callId: 'call-9', caller: 'ana'});
      const repository = fakeVoiceRepository({
        incomingCalls: jest.fn(async () => [call]),
        getCall: jest.fn(async () =>
          fakePrivateCall({callId: 'call-9', status: 'ENDED'}),
        ),
      });
      const {signals, emit} = fakeCallSignals();
      const {result} = await setup({repository, callSignals: signals});
      await act(async () => {});
      expect(result.current.phase).toBe('incoming');

      await emit();

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Llamada perdida de ana.',
      });
    });

    it('cuando el otro contesta, el aviso pasa la saliente a activa sin esperar el chequeo', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () =>
          fakePrivateCall({callId: 'call-1', status: 'ACTIVE'}),
        ),
      });
      const {signals, emit} = fakeCallSignals();
      const {result} = await setup({repository, callSignals: signals});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });
      expect(result.current.phase).toBe('outgoing');
      expect(repository.getCall).not.toHaveBeenCalled();

      await emit();

      expect(repository.getCall).toHaveBeenCalledTimes(1);
      expect(result.current.phase).toBe('active');
    });

    it('con la llamada activa, el aviso de corte la termina enseguida', async () => {
      const getCall = jest
        .fn()
        .mockResolvedValueOnce(
          fakePrivateCall({callId: 'call-1', status: 'ACTIVE'}),
        )
        .mockResolvedValue(
          fakePrivateCall({callId: 'call-1', status: 'ENDED'}),
        );
      const repository = fakeVoiceRepository({getCall});
      const {signals, emit} = fakeCallSignals();
      const {result} = await setup({repository, callSignals: signals});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });
      await emit();
      expect(result.current.phase).toBe('active');

      await emit();

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'La llamada finalizó.',
      });
    });
  });

  describe('llamadas entrantes', () => {
    it('detecta una llamada entrante sondeando al servidor', async () => {
      const call = fakePrivateCall({callId: 'call-9', caller: 'ana'});
      const repository = fakeVoiceRepository({
        incomingCalls: jest
          .fn()
          .mockResolvedValueOnce([])
          .mockResolvedValue([call]),
      });
      const {result} = await setup({repository});
      expect(result.current.phase).toBe('idle');

      await advance(INCOMING_CALLS_POLL_MS);

      expect(result.current.phase).toBe('incoming');
      expect(result.current.incoming).toEqual(call);
      expect(isRinging('callIncoming')).toBe(true);
      expect(isRinging('callOutgoing')).toBe(false);
    });

    it('al aceptar, la sala lleva el alias de quien llama y no su username', async () => {
      const call = fakePrivateCall({callId: 'call-alias', caller: 'ana'});
      const active = fakePrivateCall({
        callId: 'call-alias',
        caller: 'ana',
        status: 'ACTIVE',
      });
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
        acceptCall: jest.fn(async () => ({call: active, access: ACCESS})),
        getCall: jest.fn(async () => active),
      });
      const publicProfiles = {
        refreshSummary: jest.fn().mockResolvedValue(undefined),
        summaryFor: (username: string) => ({
          store: {value: {value: username === 'ana' ? {alias: 'Anita'} : null}},
        }),
      } as unknown as PublicProfileRepository;
      const wrapper = ({children}: {children: ReactNode}) => (
        <ProfileProvider repository={null} publicProfiles={publicProfiles}>
          <VoiceProvider
            repository={repository}
            createConnection={() => new FakeVoiceConnection()}>
            {children}
          </VoiceProvider>
        </ProfileProvider>
      );
      const {result} = await renderHook(
        () => ({calls: usePrivateCalls(), session: useVoiceSession()}),
        {wrapper},
      );
      await advance(INCOMING_CALLS_POLL_MS);

      await act(async () => {
        await result.current.calls.accept({video: false});
      });

      expect(result.current.session.room?.channelName).toBe('Anita');
    });

    it('aceptar entra a la sala con el acceso que devuelve el servidor y con la cámara', async () => {
      const call = fakePrivateCall({callId: 'call-9'});
      const active = fakePrivateCall({callId: 'call-9', status: 'ACTIVE'});
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
        acceptCall: jest.fn(async () => ({call: active, access: ACCESS})),
        getCall: jest.fn(async () => active),
      });
      const {result, connections} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);

      await act(async () => {
        await result.current.accept({video: true});
      });

      expect(repository.acceptCall).toHaveBeenCalledWith('call-9');
      expect(repository.join).not.toHaveBeenCalled();
      expect(firstConnection(connections).connect).toHaveBeenCalledWith(
        ACCESS,
        {
          muted: false,
          deafened: false,
        },
      );
      expect(
        firstConnection(connections).setCameraEnabled,
      ).toHaveBeenCalledWith(true);
      expect(result.current.phase).toBe('active');
      expect(result.current.incoming).toBeNull();
      expect(result.current.current).toEqual(active);
    });

    it('aceptar sin video no prende la cámara', async () => {
      const call = fakePrivateCall({callId: 'call-9'});
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
        acceptCall: jest.fn(async () => ({call, access: ACCESS})),
      });
      const {result, connections} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);

      await act(async () => {
        await result.current.accept({video: false});
      });

      expect(firstConnection(connections).connect).toHaveBeenCalled();
      expect(
        firstConnection(connections).setCameraEnabled,
      ).not.toHaveBeenCalled();
    });

    it('si la llamada ya no suena al aceptar avisa y vuelve a inicio', async () => {
      const call = fakePrivateCall({callId: 'call-9', conversationId: 'dm-1'});
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
        acceptCall: jest.fn(async () => {
          throw new ApiError(409, {detail: 'not ringing'});
        }),
      });
      const {result, connections} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);

      await act(async () => {
        await result.current.accept({video: false});
      });

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'La llamada ya no está disponible.',
      });
      expect(connections).toHaveLength(0);
    });

    it('rechazar descarta la llamada y el sondeo no la vuelve a mostrar', async () => {
      const call = fakePrivateCall({callId: 'call-9'});
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
      });
      const {result} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);

      await act(async () => {
        await result.current.reject();
      });
      await advance(INCOMING_CALLS_POLL_MS);

      expect(repository.rejectCall).toHaveBeenCalledWith('call-9');
      expect(result.current.phase).toBe('idle');
      expect(result.current.incoming).toBeNull();
    });

    it('si el llamante cancela mientras suena vuelve a inicio con aviso de llamada perdida', async () => {
      const call = fakePrivateCall({callId: 'call-9', caller: 'ana'});
      const repository = fakeVoiceRepository({
        incomingCalls: incomingAfterFirstPoll(call),
        getCall: jest.fn(async () =>
          fakePrivateCall({callId: 'call-9', status: 'ENDED'}),
        ),
      });
      const {result} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);
      expect(result.current.phase).toBe('incoming');

      await advance(RINGING_CALL_POLL_MS);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Llamada perdida de ana.',
      });
    });

    it('si la llamada que suena ya no existe (404) avisa y deja de consultarla', async () => {
      const call = fakePrivateCall({callId: 'call-9', caller: 'ana'});
      const repository = fakeVoiceRepository({
        incomingCalls: jest
          .fn()
          .mockResolvedValueOnce([])
          .mockResolvedValueOnce([call])
          .mockResolvedValue([]),
        getCall: jest.fn(async () => {
          throw new ApiError(404, {detail: 'not found'});
        }),
      });
      const {result} = await setup({repository});
      await advance(INCOMING_CALLS_POLL_MS);
      expect(result.current.phase).toBe('incoming');

      await advance(RINGING_CALL_POLL_MS);
      await advance(RINGING_CALL_POLL_MS * 10);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Llamada perdida de ana.',
      });
      expect(repository.getCall).toHaveBeenCalledTimes(1);
    });

    it('si falla la búsqueda de llamadas entrantes espacia las consultas', async () => {
      const repository = fakeVoiceRepository({
        incomingCalls: jest.fn(async () => {
          throw new ApiError(500, {detail: 'redis caído'});
        }),
      });
      await setup({repository});
      expect(repository.incomingCalls).toHaveBeenCalledTimes(1);

      // Tras el primer error espera el doble del intervalo.
      await advance(INCOMING_CALLS_POLL_MS);
      expect(repository.incomingCalls).toHaveBeenCalledTimes(1);
      await advance(INCOMING_CALLS_POLL_MS);
      expect(repository.incomingCalls).toHaveBeenCalledTimes(2);
    });
  });

  it('una respuesta del sondeo que llega mientras se acepta no corta la llamada', async () => {
    const call = fakePrivateCall({callId: 'call-9'});
    let resolveAccept: (value: PrivateCallAccess) => void = () => {};
    const repository = fakeVoiceRepository({
      incomingCalls: incomingAfterFirstPoll(call),
      // El servidor ya la marcó activa cuando el sondeo la consulta.
      getCall: jest.fn(async () =>
        fakePrivateCall({callId: 'call-9', status: 'ACTIVE'}),
      ),
      acceptCall: jest.fn(
        () =>
          new Promise<PrivateCallAccess>(resolve => (resolveAccept = resolve)),
      ),
    });
    const {result} = await setup({repository});
    await advance(INCOMING_CALLS_POLL_MS);

    let accepting: Promise<void> = Promise.resolve();
    await act(async () => {
      accepting = result.current.accept({video: false});
    });
    await advance(PRIVATE_CALL_POLL_MS);
    await act(async () => {
      resolveAccept({
        call: fakePrivateCall({callId: 'call-9', status: 'ACTIVE'}),
        access: ACCESS,
      });
      await accepting;
    });

    expect(repository.endCall).not.toHaveBeenCalled();
    expect(result.current.phase).toBe('active');
  });

  describe('llamadas salientes', () => {
    it('pasa de saliente a activa cuando el otro contesta', async () => {
      const ringing = fakePrivateCall({callId: 'call-1', status: 'RINGING'});
      const repository = fakeVoiceRepository({
        startCall: jest.fn(async () => ({call: ringing, access: ACCESS})),
        getCall: jest.fn(async () =>
          fakePrivateCall({callId: 'call-1', status: 'ACTIVE'}),
        ),
      });
      const {result, connections} = await setup({repository});

      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      expect(repository.startCall).toHaveBeenCalledWith('dm-1', false);
      expect(repository.join).not.toHaveBeenCalled();
      expect(firstConnection(connections).connect).toHaveBeenCalledWith(
        ACCESS,
        {
          muted: false,
          deafened: false,
        },
      );
      expect(result.current.phase).toBe('outgoing');
      expect(result.current.current).toEqual(ringing);
      expect(isRinging('callOutgoing')).toBe(true);

      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);

      expect(result.current.phase).toBe('active');
      expect(isRinging('callOutgoing')).toBe(false);
      expect(isRinging('callIncoming')).toBe(false);
    });

    it('si el otro rechaza avisa en la conversación y deja la sala', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => fakePrivateCall({status: 'REJECTED'})),
      });
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);

      expect(result.current.phase).toBe('idle');
      expect(result.current.current).toBeNull();
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Ana rechazó la llamada.',
      });
      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
    });

    it('si nadie contesta avisa que no respondió', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => fakePrivateCall({status: 'MISSED'})),
      });
      const {result} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Ana no respondió.',
      });
    });

    it('si la llamada propia ya no existe (404) la da por terminada y deja de sondear', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => {
          throw new ApiError(404, {detail: 'not found'});
        }),
      });
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);
      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY * 10);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'La llamada finalizó.',
      });
      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
      expect(repository.getCall).toHaveBeenCalledTimes(1);
    });

    it('con la llamada activa consulta al servidor solo cada tantos chequeos', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => fakePrivateCall({status: 'ACTIVE'})),
      });
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });
      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);
      expect(result.current.phase).toBe('active');
      await act(async () => {
        firstConnection(connections).emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
          {username: 'ana', muted: false},
        ]);
      });
      const before = (repository.getCall as jest.Mock).mock.calls.length;

      for (let i = 0; i < ACTIVE_CALL_SERVER_CHECK_EVERY - 1; i += 1) {
        await advance(PRIVATE_CALL_POLL_MS);
      }
      expect(repository.getCall).toHaveBeenCalledTimes(before);
      await advance(PRIVATE_CALL_POLL_MS);
      expect(repository.getCall).toHaveBeenCalledTimes(before + 1);
      expect(result.current.phase).toBe('active');
    });

    it('si el usuario ya está en otra llamada avisa y no entra a ninguna sala', async () => {
      const repository = fakeVoiceRepository({
        startCall: jest.fn(async () => {
          throw new PrivateCallBusyError();
        }),
      });
      const {result, connections} = await setup({repository});

      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'Ya hay una llamada en curso.',
      });
      expect(repository.join).not.toHaveBeenCalled();
      expect(connections).toHaveLength(0);
    });

    it('si no se puede conectar a la sala termina la llamada y avisa', async () => {
      const repository = fakeVoiceRepository({
        startCall: jest.fn(async () => ({
          call: fakePrivateCall({callId: 'call-1'}),
          access: ACCESS,
        })),
      });
      const {result} = await setup({
        repository,
        configure: connection =>
          connection.connect.mockRejectedValueOnce(new Error('ICE failed')),
      });

      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      expect(repository.endCall).toHaveBeenCalledWith('call-1');
      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: PRIVATE_CALL_CONNECT_ERROR,
      });
    });

    it('colgar termina la llamada en el servidor y vuelve a inicio sin aviso', async () => {
      const repository = fakeVoiceRepository();
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await act(async () => {
        await result.current.hangUp();
      });

      expect(repository.endCall).toHaveBeenCalledWith('call-1');
      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
      expect(result.current.phase).toBe('idle');
      expect(result.current.current).toBeNull();
      expect(result.current.notice).toBeNull();
    });

    it('si el otro sale de la sala la llamada finaliza tras un chequeo sin él', async () => {
      const repository = fakeVoiceRepository({
        getCall: jest.fn(async () => fakePrivateCall({status: 'ACTIVE'})),
      });
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });
      await advanceChecks(OUTGOING_CALL_SERVER_CHECK_EVERY);
      expect(result.current.phase).toBe('active');

      await act(async () => {
        firstConnection(connections).emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
          {username: 'ana', muted: false},
        ]);
      });
      await advance(PRIVATE_CALL_POLL_MS);
      await act(async () => {
        firstConnection(connections).emitParticipants([
          {username: 'nico', muted: false, isLocal: true},
        ]);
      });
      await advance(PRIVATE_CALL_POLL_MS);
      expect(result.current.phase).toBe('active');

      await advance(PRIVATE_CALL_POLL_MS);

      expect(result.current.phase).toBe('idle');
      expect(result.current.notice).toEqual({
        conversationId: 'dm-1',
        message: 'La llamada finalizó.',
      });
      expect(firstConnection(connections).disconnect).toHaveBeenCalled();
    });

    it('si se cae la sala la llamada termina en el servidor', async () => {
      const repository = fakeVoiceRepository();
      const {result, connections} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await act(async () => {
        firstConnection(connections).dropConnection();
      });

      expect(repository.endCall).toHaveBeenCalledWith('call-1');
      expect(result.current.phase).toBe('idle');
      expect(result.current.current).toBeNull();
    });

    it('al desmontar con una llamada abierta la termina en el servidor', async () => {
      const repository = fakeVoiceRepository();
      const {result, unmount} = await setup({repository});
      await act(async () => {
        await result.current.start(PEER, {video: false});
      });

      await unmount();

      expect(repository.endCall).toHaveBeenCalledWith('call-1');
    });
  });

  it('dismissNotice quita el aviso', async () => {
    const repository = fakeVoiceRepository({
      startCall: jest.fn(async () => {
        throw new PrivateCallBusyError();
      }),
    });
    const {result} = await setup({repository});
    await act(async () => {
      await result.current.start(PEER, {video: false});
    });
    expect(result.current.notice).not.toBeNull();

    await act(async () => {
      result.current.dismissNotice();
    });

    expect(result.current.notice).toBeNull();
  });

  it('notify deja el aviso en la conversación indicada sin iniciar ninguna llamada', async () => {
    const {result, repository} = await setup();

    await act(async () => {
      result.current.notify('draft:ana', draftCallMessage('Ana'));
    });

    expect(result.current.notice).toEqual({
      conversationId: 'draft:ana',
      message: 'Para llamar a Ana, primero mandale un mensaje.',
    });
    expect(result.current.phase).toBe('idle');
    expect(repository.startCall).not.toHaveBeenCalled();
  });
});
