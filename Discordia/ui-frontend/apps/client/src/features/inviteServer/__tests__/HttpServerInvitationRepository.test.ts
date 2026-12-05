import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpServerInvitationRepository} from '../data/HttpServerInvitationRepository';
import {
  InvitationNotAllowedError,
  InvitationServerNotFoundError,
} from '../model/ServerInvitationRepository';

const invitationResponse = {
  token: 'abc123',
  serverId: 'server-1',
  createdBy: 'mateo',
  createdAt: '2026-10-05T12:00:00Z',
  expiresAt: '2026-10-12T12:00:00Z',
  maxUses: 10,
};

function setup(status = 201, body: unknown = invitationResponse) {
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
  return {repository: new HttpServerInvitationRepository(client), fetchFn};
}

describe('HttpServerInvitationRepository', () => {
  it('envía POST autenticado con los límites y devuelve el token', async () => {
    const {repository, fetchFn} = setup();

    await expect(
      repository.createInvitation('server-1', {
        maxAgeSeconds: 3600,
        maxUses: 10,
      }),
    ).resolves.toEqual({
      token: 'abc123',
      expiresAt: '2026-10-12T12:00:00Z',
      maxUses: 10,
    });
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/server-1/invitations',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({maxAgeSeconds: 3600, maxUses: 10}),
      },
    );
  });

  it('traduce el 403 a que el usuario no puede invitar', async () => {
    const {repository} = setup(403, {detail: 'Access denied'});
    await expect(
      repository.createInvitation('server-1', {maxAgeSeconds: 0, maxUses: 0}),
    ).rejects.toBeInstanceOf(InvitationNotAllowedError);
  });

  it('traduce el 404 a que el servidor no existe', async () => {
    const {repository} = setup(404, {detail: 'Server not found'});
    await expect(
      repository.createInvitation('server-1', {maxAgeSeconds: 0, maxUses: 0}),
    ).rejects.toBeInstanceOf(InvitationServerNotFoundError);
  });

  it('propaga los demás errores HTTP', async () => {
    const {repository} = setup(500, {detail: 'Boom'});
    await expect(
      repository.createInvitation('server-1', {maxAgeSeconds: 0, maxUses: 0}),
    ).rejects.toBeInstanceOf(ApiError);
  });

  it('lista las invitaciones activas sin exponer tokens', async () => {
    const activeInvitation = {
      invitationId: 'invitation-1',
      serverId: 'server-1',
      createdBy: 'mateo',
      createdAt: '2026-10-05T12:00:00Z',
      expiresAt: null,
      maxUses: null,
      useCount: 2,
    };
    const {repository, fetchFn} = setup(200, [activeInvitation]);

    await expect(repository.listActiveInvitations('server-1')).resolves.toEqual(
      [
        {
          invitationId: 'invitation-1',
          createdBy: 'mateo',
          createdAt: '2026-10-05T12:00:00Z',
          expiresAt: null,
          maxUses: null,
          useCount: 2,
        },
      ],
    );
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/server-1/invitations',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('revoca una invitación activa', async () => {
    const {repository, fetchFn} = setup(204, undefined);

    await expect(
      repository.revokeInvitation('server-1', 'invitation-1'),
    ).resolves.toBeUndefined();
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/server-1/invitations/invitation-1',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });
});
