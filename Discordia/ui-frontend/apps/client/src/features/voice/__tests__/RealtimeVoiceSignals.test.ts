import {BehaviorSubject, Subject} from 'rxjs';

import type {
  RealtimeConnectionState,
  RealtimeEventSource,
  RealtimeFrame,
} from '../../../shared/realtime/model/RealtimeEventSource';
import {
  realtimeCallSignals,
  realtimeParticipantSignals,
} from '../data/RealtimeVoiceSignals';

const CALL_ID = '00000000-0000-4000-8000-0000000000c1';

function fakeSource() {
  const frames = new Subject<RealtimeFrame>();
  const states = new BehaviorSubject<RealtimeConnectionState>({
    status: 'ready',
    generation: 1,
  });
  const source: RealtimeEventSource = {
    frames$: frames.asObservable(),
    connectionState$: states.asObservable(),
    start: () => {},
    dispose: () => {},
  };
  return {
    source,
    frame: (frame: RealtimeFrame) => frames.next(frame),
    state: (status: RealtimeConnectionState['status'], generation = 1) =>
      states.next({status, generation}),
  };
}

describe('realtimeCallSignals', () => {
  it('avisa con cada frame call-refresh válido', () => {
    const {source, frame} = fakeSource();
    const listener = jest.fn();
    realtimeCallSignals(source).subscribe(listener);

    frame({type: 'call-refresh', callId: CALL_ID});
    frame({type: 'call-refresh', callId: CALL_ID});

    expect(listener).toHaveBeenCalledTimes(2);
  });

  it('ignora otros frames y call-refresh mal formados', () => {
    const {source, frame} = fakeSource();
    const listener = jest.fn();
    realtimeCallSignals(source).subscribe(listener);

    frame({type: 'thumbnail-refresh', username: 'ana'});
    frame({type: 'call-refresh', callId: 'no-es-uuid'});
    frame({type: 'call-refresh'});

    expect(listener).not.toHaveBeenCalled();
  });

  it('la conexión inicial no avisa, pero una reconexión sí', () => {
    const {source, state} = fakeSource();
    const listener = jest.fn();
    realtimeCallSignals(source).subscribe(listener);
    expect(listener).not.toHaveBeenCalled();

    state('disconnected');
    state('connecting', 2);
    expect(listener).not.toHaveBeenCalled();
    state('ready', 2);

    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('al desuscribirse deja de avisar', () => {
    const {source, frame, state} = fakeSource();
    const listener = jest.fn();
    const unsubscribe = realtimeCallSignals(source).subscribe(listener);

    unsubscribe();
    frame({type: 'call-refresh', callId: CALL_ID});
    state('disconnected');
    state('ready', 2);

    expect(listener).not.toHaveBeenCalled();
  });
});

describe('realtimeParticipantSignals', () => {
  const SERVER = '00000000-0000-4000-8000-000000000001';
  const OTHER = '00000000-0000-4000-8000-000000000009';
  const CHANNEL = '00000000-0000-4000-8000-000000000002';

  it('avisa solo con los frames del servidor pedido', () => {
    const {source, frame} = fakeSource();
    const listener = jest.fn();
    realtimeParticipantSignals(source).subscribe(SERVER, listener);

    frame({
      type: 'voice-participants-refresh',
      serverId: SERVER.toUpperCase(),
      channelId: CHANNEL,
    });
    frame({
      type: 'voice-participants-refresh',
      serverId: OTHER,
      channelId: CHANNEL,
    });
    frame({type: 'voice-participants-refresh', serverId: SERVER});
    frame({type: 'call-refresh', callId: CALL_ID});

    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('avisa al reconectarse el socket', () => {
    const {source, state} = fakeSource();
    const listener = jest.fn();
    realtimeParticipantSignals(source).subscribe(SERVER, listener);

    state('disconnected');
    state('ready', 2);

    expect(listener).toHaveBeenCalledTimes(1);
  });
});
