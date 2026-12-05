import {ApiClient} from '@discordia/api-client';

import {HttpBlockRepository} from '../data/HttpBlockRepository';

it('lista, bloquea y desbloquea usuarios a través del Gateway', async () => {
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          items: [{username: 'mateo', createdAt: '2026-11-24T00:00:00Z'}],
        }),
        {status: 200},
      ),
    )
    .mockResolvedValueOnce(new Response(null, {status: 204}))
    .mockResolvedValueOnce(new Response(null, {status: 204}));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    fetchFn,
    tokenStore: {
      getAccessToken: () => 'test-access',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
  });
  const repository = new HttpBlockRepository(client);

  await expect(repository.list()).resolves.toEqual([
    {username: 'mateo', createdAt: '2026-11-24T00:00:00Z'},
  ]);
  await repository.block('mateo');
  await repository.unblock('mateo');

  expect(fetchFn).toHaveBeenNthCalledWith(
    1,
    'https://gateway.example/api/v1/users/me/blocks',
    expect.objectContaining({
      method: 'GET',
      headers: {Authorization: 'Bearer test-access'},
    }),
  );
  expect(fetchFn).toHaveBeenNthCalledWith(
    2,
    'https://gateway.example/api/v1/users/me/blocks/mateo',
    expect.objectContaining({method: 'PUT'}),
  );
  expect(fetchFn).toHaveBeenNthCalledWith(
    3,
    'https://gateway.example/api/v1/users/me/blocks/mateo',
    expect.objectContaining({method: 'DELETE'}),
  );
});
