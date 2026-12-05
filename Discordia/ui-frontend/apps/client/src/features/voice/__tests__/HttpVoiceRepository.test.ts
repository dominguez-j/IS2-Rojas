import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpVoiceRepository} from '../data/HttpVoiceRepository';
import {
  PrivateCallBlockedError,
  PrivateCallBusyError,
  PrivateCallUnavailableError,
  VoiceAccessDeniedError,
} from '../model/VoiceModel';

const SERVER_ID = 'server-1';
const CHANNEL_ID = 'voice-1';
const CALL_ID = 'call-1';

const CALL = {
  callId: CALL_ID,
  conversationId: 'dm-1',
  caller: 'ana',
  callee: 'nico',
  status: 'RINGING',
  video: true,
  createdAt: '2026-11-13T12:00:00.000Z',
};

function setup(status: number, body: unknown) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: status >= 200 && status < 300,
    status,
    text: async () => (body === undefined ? '' : JSON.stringify(body)),
  });
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  return {repository: new HttpVoiceRepository(client), fetchFn};
}

describe('HttpVoiceRepository', () => {
  it('join pide el token de LiveKit del canal de voz', async () => {
    const {repository, fetchFn} = setup(200, {
      url: 'wss://lk.example',
      token: 'jwt',
    });

    const access = await repository.join(SERVER_ID, CHANNEL_ID);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/voice/servers/${SERVER_ID}/channels/${CHANNEL_ID}/token`,
      {
        method: 'POST',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
    expect(access).toEqual({url: 'wss://lk.example', token: 'jwt'});
  });

  it.each([403, 404])('join traduce el %i a falta de permiso', async status => {
    const {repository} = setup(status, {detail: 'nope'});

    await expect(repository.join(SERVER_ID, CHANNEL_ID)).rejects.toBeInstanceOf(
      VoiceAccessDeniedError,
    );
  });

  it('participants agrupa los conectados por canal', async () => {
    const {repository, fetchFn} = setup(200, {
      channels: [
        {channelId: 'voice-1', participants: [{username: 'ana', muted: true}]},
        {channelId: 'voice-2', participants: []},
      ],
    });

    const participants = await repository.participants(SERVER_ID);

    expect(fetchFn.mock.calls[0][0]).toBe(
      `https://gateway.example/api/v1/voice/servers/${SERVER_ID}/participants`,
    );
    expect(participants).toEqual({
      'voice-1': [
        {
          username: 'ana',
          muted: true,
          deafened: false,
          camera: false,
          screenSharing: false,
        },
      ],
      'voice-2': [],
    });
  });

  it('participants informa quién está ensordecido, con cámara o compartiendo pantalla', async () => {
    const {repository} = setup(200, {
      channels: [
        {
          channelId: 'voice-1',
          participants: [
            {
              username: 'ana',
              muted: true,
              deafened: true,
              camera: true,
              screenSharing: true,
            },
          ],
        },
      ],
    });

    const participants = await repository.participants(SERVER_ID);

    expect(participants['voice-1']?.[0]).toEqual({
      username: 'ana',
      muted: true,
      deafened: true,
      camera: true,
      screenSharing: true,
    });
  });

  describe('llamadas privadas', () => {
    it('startCall pide la llamada con conversación y video y devuelve su acceso', async () => {
      const {repository, fetchFn} = setup(201, {
        call: CALL,
        url: 'wss://lk.example',
        token: 'jwt',
      });

      const result = await repository.startCall('dm-1', true);

      expect(fetchFn).toHaveBeenCalledWith(
        'https://gateway.example/api/v1/voice/calls',
        {
          method: 'POST',
          headers: {
            Authorization: 'Bearer test-access-token',
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({conversationId: 'dm-1', video: true}),
        },
      );
      expect(result).toEqual({
        call: CALL,
        access: {url: 'wss://lk.example', token: 'jwt'},
      });
    });

    it('startCall traduce el 409 a llamada en curso', async () => {
      const {repository} = setup(409, {detail: 'busy'});

      await expect(repository.startCall('dm-1', false)).rejects.toBeInstanceOf(
        PrivateCallBusyError,
      );
    });

    it('startCall traduce el 403 a contacto bloqueado', async () => {
      const {repository} = setup(403, {detail: 'blocked'});

      await expect(repository.startCall('dm-1', false)).rejects.toBeInstanceOf(
        PrivateCallBlockedError,
      );
    });

    it('startCall traduce el 404 a conversación no disponible', async () => {
      const {repository} = setup(404, {detail: 'not found'});

      await expect(repository.startCall('dm-1', false)).rejects.toBeInstanceOf(
        PrivateCallUnavailableError,
      );
    });

    it('incomingCalls devuelve los items de la respuesta', async () => {
      const {repository, fetchFn} = setup(200, {items: [CALL]});

      const calls = await repository.incomingCalls();

      expect(fetchFn.mock.calls[0][0]).toBe(
        'https://gateway.example/api/v1/voice/calls/incoming',
      );
      expect(calls).toEqual([CALL]);
    });

    it('currentCall devuelve null cuando el servidor responde 204', async () => {
      const {repository, fetchFn} = setup(204, undefined);

      const call = await repository.currentCall();

      expect(fetchFn.mock.calls[0][0]).toBe(
        'https://gateway.example/api/v1/voice/calls/current',
      );
      expect(call).toBeNull();
    });

    it('currentCall devuelve la llamada en curso', async () => {
      const {repository} = setup(200, CALL);

      await expect(repository.currentCall()).resolves.toEqual(CALL);
    });

    it('getCall consulta la llamada por id', async () => {
      const {repository, fetchFn} = setup(200, CALL);

      const call = await repository.getCall(CALL_ID);

      expect(fetchFn.mock.calls[0][0]).toBe(
        `https://gateway.example/api/v1/voice/calls/${CALL_ID}`,
      );
      expect(call).toEqual(CALL);
    });

    it('acceptCall devuelve la llamada con el acceso a su sala', async () => {
      const active = {...CALL, status: 'ACTIVE'};
      const {repository, fetchFn} = setup(200, {
        call: active,
        url: 'wss://lk',
        token: 't',
      });

      const result = await repository.acceptCall(CALL_ID);

      expect(fetchFn.mock.calls[0][0]).toBe(
        `https://gateway.example/api/v1/voice/calls/${CALL_ID}/accept`,
      );
      expect(fetchFn.mock.calls[0][1].method).toBe('POST');
      expect(result).toEqual({
        call: active,
        access: {url: 'wss://lk', token: 't'},
      });
    });

    it('acceptCall deja llegar el 409 de una llamada que ya no suena', async () => {
      const {repository} = setup(409, {detail: 'not ringing'});

      await expect(repository.acceptCall(CALL_ID)).rejects.toMatchObject({
        status: 409,
      });
      await expect(repository.acceptCall(CALL_ID)).rejects.toBeInstanceOf(
        ApiError,
      );
    });

    it.each([
      ['rejectCall', 'reject'],
      ['endCall', 'end'],
    ] as const)(
      '%s hace POST a /%s y devuelve la llamada',
      async (method, segment) => {
        const {repository, fetchFn} = setup(200, {...CALL, status: 'ENDED'});

        const call = await repository[method](CALL_ID);

        expect(fetchFn.mock.calls[0][0]).toBe(
          `https://gateway.example/api/v1/voice/calls/${CALL_ID}/${segment}`,
        );
        expect(fetchFn.mock.calls[0][1].method).toBe('POST');
        expect(call.status).toBe('ENDED');
      },
    );
  });
});
