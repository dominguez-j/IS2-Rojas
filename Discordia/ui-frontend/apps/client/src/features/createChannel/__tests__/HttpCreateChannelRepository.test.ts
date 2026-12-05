import {ApiClient, ApiError, Endpoints} from '@discordia/api-client';

import {HttpCreateChannelRepository} from '../data/HttpCreateChannelRepository';

function setup(status = 201) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(status === 201 ? {} : {detail: 'Error'}),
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
  return {repository: new HttpCreateChannelRepository(client), fetchFn};
}

describe('HttpCreateChannelRepository', () => {
  it('envía POST autenticado con serverId, name y type', async () => {
    const {repository, fetchFn} = setup();
    await expect(
      repository.createChannel('server-1', 'general', 'TEXT'),
    ).resolves.toBeUndefined();
    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example${Endpoints.servers.createChannel}`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({
          serverId: 'server-1',
          name: 'general',
          type: 'TEXT',
          categoryId: undefined,
        }),
      },
    );
  });

  it('envía POST autenticado con categoryId opcional', async () => {
    const {repository, fetchFn} = setup();
    await expect(
      repository.createChannel('server-1', 'general', 'TEXT', 'cat-1'),
    ).resolves.toBeUndefined();
    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example${Endpoints.servers.createChannel}`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({
          serverId: 'server-1',
          name: 'general',
          type: 'TEXT',
          categoryId: 'cat-1',
        }),
      },
    );
  });

  it.each([400, 500])('propaga el error HTTP %i', async status => {
    const {repository} = setup(status);
    await expect(
      repository.createChannel('server-1', 'general', 'TEXT'),
    ).rejects.toBeInstanceOf(ApiError);
  });
});
