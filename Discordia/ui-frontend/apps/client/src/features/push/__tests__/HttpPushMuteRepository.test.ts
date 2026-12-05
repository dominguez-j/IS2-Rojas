import {ApiClient} from '@discordia/api-client';

import {HttpPushMuteRepository} from '../data/HttpPushMuteRepository';

test.each([
  ['server', 'server-id'],
  ['channel', 'channel-id'],
  ['user', 'ana.lopez'],
] as const)(
  'lee, guarda y quita el silencio de %s por el Gateway',
  async (scope, id) => {
    const initial = {muted: false, mutedUntil: null};
    const updated = {muted: true, mutedUntil: null};
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify(initial), {status: 200}),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(updated), {status: 200}),
      )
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
    const repository = new HttpPushMuteRepository(client);
    const target = {scope, id, label: 'Destino'};
    const url = `https://gateway.example/api/v1/notifications/mutes/${scope}/${id}`;

    await expect(repository.get(target)).resolves.toEqual(initial);
    await expect(repository.mute(target, '')).resolves.toEqual(updated);
    await repository.unmute(target);

    expect(fetchFn).toHaveBeenNthCalledWith(
      1,
      url,
      expect.objectContaining({
        method: 'GET',
        headers: {Authorization: 'Bearer test-access'},
      }),
    );
    expect(fetchFn).toHaveBeenNthCalledWith(
      2,
      url,
      expect.objectContaining({
        method: 'PUT',
        body: '{"duration":""}',
      }),
    );
    expect(fetchFn).toHaveBeenNthCalledWith(
      3,
      url,
      expect.objectContaining({
        method: 'DELETE',
      }),
    );
  },
);
