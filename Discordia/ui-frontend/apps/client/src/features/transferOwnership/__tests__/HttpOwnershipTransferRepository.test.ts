import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpOwnershipTransferRepository} from '../data/HttpOwnershipTransferRepository';
import {
  TransferAlreadyPendingError,
  TransferAlreadyRespondedError,
  TransferNotAllowedError,
  TransferTargetNotMemberError,
} from '../model/OwnershipTransferErrors';

const SERVER_ID = '01a0cf38-c96c-7cc1-86a4-ac40b76eab9d';
const TRANSFER_ID = '01a0cf38-c96c-7cc1-86a4-ac40b76eab9e';

function transferResponse(overrides: Partial<Record<string, unknown>> = {}) {
  return {
    transferId: TRANSFER_ID,
    serverId: SERVER_ID,
    serverName: 'Devs Club',
    fromUsername: 'owner',
    toUsername: 'juan',
    status: 'PENDING',
    createdAt: '2026-10-06T12:00:00Z',
    respondedAt: null,
    ...overrides,
  };
}

const pendingTransfer = {
  id: TRANSFER_ID,
  serverId: SERVER_ID,
  serverName: 'Devs Club',
  fromUsername: 'owner',
  toUsername: 'juan',
  status: 'pending',
};

function response(status: number, body: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  };
}

function setup(status: number, body: unknown) {
  const fetchFn = jest.fn().mockResolvedValue(response(status, body));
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
  return {repository: new HttpOwnershipTransferRepository(client), fetchFn};
}

const authHeaders = {Authorization: 'Bearer test-access-token'};

describe('HttpOwnershipTransferRepository', () => {
  it('requestTransfer hace POST con el destinatario y mapea la respuesta', async () => {
    const {repository, fetchFn} = setup(201, transferResponse());

    const transfer = await repository.requestTransfer(SERVER_ID, 'juan');

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/ownership-transfers`,
      {
        method: 'POST',
        headers: {...authHeaders, 'Content-Type': 'application/json'},
        body: JSON.stringify({targetUsername: 'juan'}),
      },
    );
    expect(transfer).toEqual(pendingTransfer);
  });

  it.each([
    [422, TransferTargetNotMemberError],
    [409, TransferAlreadyPendingError],
    [403, TransferNotAllowedError],
  ])(
    'requestTransfer traduce el %i a un error de dominio',
    async (status, ErrorType) => {
      const {repository} = setup(status, {status, detail: 'boom'});

      await expect(
        repository.requestTransfer(SERVER_ID, 'juan'),
      ).rejects.toBeInstanceOf(ErrorType);
    },
  );

  it('requestTransfer propaga los errores sin traducción', async () => {
    const {repository} = setup(500, {error: 'boom'});

    await expect(
      repository.requestTransfer(SERVER_ID, 'juan'),
    ).rejects.toBeInstanceOf(ApiError);
  });

  it('getPendingTransfer devuelve la pendiente del servidor', async () => {
    const {repository, fetchFn} = setup(200, [transferResponse()]);

    await expect(repository.getPendingTransfer(SERVER_ID)).resolves.toEqual(
      pendingTransfer,
    );
    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/ownership-transfers`,
      {method: 'GET', headers: authHeaders, body: undefined},
    );
  });

  it('getPendingTransfer devuelve null si no hay pendiente', async () => {
    const {repository} = setup(200, []);

    await expect(repository.getPendingTransfer(SERVER_ID)).resolves.toBeNull();
  });

  it('listReceivedTransfers pide las recibidas del usuario actual', async () => {
    const {repository, fetchFn} = setup(200, [transferResponse()]);

    await expect(repository.listReceivedTransfers()).resolves.toEqual([
      pendingTransfer,
    ]);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/users/me/ownership-transfers',
      {method: 'GET', headers: authHeaders, body: undefined},
    );
  });

  it('acceptTransfer hace POST a accept y devuelve la transferencia aceptada', async () => {
    const {repository, fetchFn} = setup(
      200,
      transferResponse({
        status: 'ACCEPTED',
        respondedAt: '2026-10-06T13:00:00Z',
      }),
    );

    const transfer = await repository.acceptTransfer(TRANSFER_ID);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/ownership-transfers/${TRANSFER_ID}/accept`,
      {method: 'POST', headers: authHeaders, body: undefined},
    );
    expect(transfer.status).toBe('accepted');
  });

  it('rejectTransfer hace POST a reject y devuelve la transferencia rechazada', async () => {
    const {repository, fetchFn} = setup(
      200,
      transferResponse({status: 'REJECTED'}),
    );

    const transfer = await repository.rejectTransfer(TRANSFER_ID);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/ownership-transfers/${TRANSFER_ID}/reject`,
      {method: 'POST', headers: authHeaders, body: undefined},
    );
    expect(transfer.status).toBe('rejected');
  });

  it.each([
    [409, TransferAlreadyRespondedError],
    [404, TransferAlreadyRespondedError],
    [403, TransferNotAllowedError],
    [422, TransferTargetNotMemberError],
  ])(
    'acceptTransfer traduce el %i a un error de dominio',
    async (status, ErrorType) => {
      const {repository} = setup(status, {status, detail: 'boom'});

      await expect(
        repository.acceptTransfer(TRANSFER_ID),
      ).rejects.toBeInstanceOf(ErrorType);
    },
  );

  it('rejectTransfer no traduce el 422: solo aceptar exige seguir siendo miembro', async () => {
    const {repository} = setup(422, {status: 422, detail: 'boom'});

    await expect(repository.rejectTransfer(TRANSFER_ID)).rejects.toBeInstanceOf(
      ApiError,
    );
  });
});
