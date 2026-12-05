import {ApiClient, ApiError} from '@discordia/api-client';

import {HttpCreateServerRepository} from '../data/HttpCreateServerRepository';

function setup(status = 201) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: status >= 200 && status < 300,
    status,
    text: async () =>
      JSON.stringify(
        status === 201
          ? {serverId: 'server-1', name: 'Devs'}
          : {detail: 'Error'},
      ),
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
  return {repository: new HttpCreateServerRepository(client), fetchFn};
}

describe('HttpCreateServerRepository', () => {
  it.each([undefined, 'Comunidad de desarrollo'])(
    'envía POST autenticado con descripción %j',
    async description => {
      const {repository, fetchFn} = setup();
      await expect(repository.createServer('Devs', description)).resolves.toBe(
        'server-1',
      );
      expect(fetchFn).toHaveBeenCalledTimes(1);
      expect(fetchFn).toHaveBeenCalledWith(
        'https://gateway.example/api/v1/servers/',
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: 'Bearer test-access-token',
          },
          body: JSON.stringify({
            name: 'Devs',
            ...(description === undefined ? {} : {description}),
          }),
        },
      );
    },
  );

  it.each([400, 500])('propaga el error HTTP %i', async status => {
    const {repository} = setup(status);
    await expect(repository.createServer('Devs')).rejects.toBeInstanceOf(
      ApiError,
    );
  });

  it('propaga errores de red', async () => {
    const {repository, fetchFn} = setup();
    const error = new TypeError('Network request failed');
    fetchFn.mockRejectedValueOnce(error);
    await expect(repository.createServer('Devs')).rejects.toBe(error);
  });

  it('envía texto con sintaxis SQL y HTML solo dentro del body JSON', async () => {
    const {repository, fetchFn} = setup();
    const name = "Dev's; DROP TABLE servers;--";
    const description = '<script>alert("xss")</script>';

    await repository.createServer(name, description);

    const [url, init] = fetchFn.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('https://gateway.example/api/v1/servers/');
    expect(init.body).toBe(JSON.stringify({name, description}));
    expect(JSON.parse(init.body as string)).toEqual({name, description});
  });
});
