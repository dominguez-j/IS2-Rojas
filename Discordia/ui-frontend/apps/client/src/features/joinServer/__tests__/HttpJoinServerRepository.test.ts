import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpJoinServerRepository} from '../data/HttpJoinServerRepository';
import {
  InvitationBannedError,
  InvitationUnavailableError,
} from '../model/JoinServerRepository';

function setup(status = 200, body: unknown = {}) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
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
  return {repository: new HttpJoinServerRepository(client), fetchFn};
}

describe('HttpJoinServerRepository', () => {
  it('se une con el token y devuelve el servidor', async () => {
    const {repository, fetchFn} = setup(200, {
      serverId: 'server-1',
      username: 'mateo',
      joinedAt: '2026-10-05T12:00:00Z',
    });

    await expect(repository.joinServer('abc 123')).resolves.toEqual({
      serverId: 'server-1',
    });
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/invitations/abc%20123/join',
      {
        method: 'POST',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it.each([404, 422])(
    'traduce el %i a una invitación no disponible',
    async status => {
      const {repository} = setup(status, {detail: 'Invitation unavailable'});
      await expect(repository.joinServer('abc')).rejects.toBeInstanceOf(
        InvitationUnavailableError,
      );
    },
  );

  it('traduce el 403 a un baneo, no a una invitación inválida', async () => {
    const {repository} = setup(403, {
      detail: 'User ana is banned from server server-1',
    });
    await expect(repository.joinServer('abc')).rejects.toBeInstanceOf(
      InvitationBannedError,
    );
  });

  it('propaga los demás errores HTTP', async () => {
    const {repository} = setup(500, {detail: 'Boom'});
    await expect(repository.joinServer('abc')).rejects.toBeInstanceOf(ApiError);
  });
});
