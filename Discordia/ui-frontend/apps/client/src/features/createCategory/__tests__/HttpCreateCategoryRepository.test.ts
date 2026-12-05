import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpCreateCategoryRepository} from '../data/HttpCreateCategoryRepository';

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
  return {repository: new HttpCreateCategoryRepository(client), fetchFn};
}

describe('HttpCreateCategoryRepository', () => {
  it('envía POST autenticado con serverId y name', async () => {
    const {repository, fetchFn} = setup();
    await expect(
      repository.createCategory('server-1', 'general'),
    ).resolves.toBeUndefined();
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/categories',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({serverId: 'server-1', name: 'general'}),
      },
    );
  });

  // El endpoint todavía no existe: el 404 del gateway tiene que propagarse para
  // que la pantalla muestre el error de submit.
  it.each([400, 404, 500])('propaga el error HTTP %i', async status => {
    const {repository} = setup(status);
    await expect(
      repository.createCategory('server-1', 'general'),
    ).rejects.toBeInstanceOf(ApiError);
  });
});
