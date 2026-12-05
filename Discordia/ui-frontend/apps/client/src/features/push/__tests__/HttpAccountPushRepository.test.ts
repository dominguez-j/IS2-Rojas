import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';
import {HttpAccountPushRepository} from '../data/HttpAccountPushRepository';
import {syncAccountPush} from '../data/AccountPushRepository';

const signal = new AbortController().signal;
const destination = {
  id: 'physical',
  platform: 'android' as const,
  token: 'ExpoPushToken[fixture]',
};
const transport = Endpoints.notifications.destination(destination.id);
const own = Endpoints.notifications.association(destination.id);

function setup() {
  const request = jest.fn();
  const repository = new HttpAccountPushRepository({
    requestResponse: request,
  } as unknown as ApiClient);
  return {request, repository};
}

function lease(version: string, paused = false) {
  return new Response(
    JSON.stringify({expiresAt: '2099-01-01T00:00:00Z', paused}),
    {
      headers: {ETag: version},
    },
  );
}

test('reusa el destino físico y confirma la sesión de una asociación pausada', async () => {
  const {request, repository} = setup();
  request
    .mockResolvedValueOnce(
      new Response(null, {status: 204, headers: {ETag: '"generation"'}}),
    )
    .mockResolvedValueOnce(new Response(null, {status: 204}))
    .mockResolvedValueOnce(lease('"account"', true))
    .mockResolvedValueOnce(lease('"rebound"', true));
  await expect(
    syncAccountPush(repository, destination, signal, Date.now(), true),
  ).resolves.toMatchObject({etag: '"rebound"', paused: true});
  expect(request.mock.calls).toEqual([
    [transport, {signal}],
    [
      transport,
      {
        method: 'PUT',
        headers: {'If-Match': '"generation"'},
        body: {platform: 'android', provider: 'expo', token: destination.token},
        signal,
      },
    ],
    [own, {signal}],
    [own, {method: 'PUT', headers: {'If-Match': '"account"'}, signal}],
  ]);
});

test('crea Web Push sin ETag cuando NS todavía no conoce el destino', async () => {
  const {request, repository} = setup();
  request
    .mockRejectedValueOnce(new ApiError(404, null))
    .mockResolvedValueOnce(new Response(null, {status: 204}));
  await repository.ensureDestination(
    {...destination, platform: 'web', token: 'subscription'},
    signal,
  );
  expect(request.mock.calls[1]).toEqual([
    transport,
    {
      method: 'PUT',
      headers: undefined,
      body: {platform: 'web', provider: 'webpush', token: 'subscription'},
      signal,
    },
  ]);
});

test('usa el ETag de la asociación para pausar y propaga los conflictos de destino', async () => {
  const {request, repository} = setup();
  request
    .mockResolvedValueOnce(new Response(null, {status: 204}))
    .mockResolvedValueOnce(lease('"paused"', true));
  await expect(
    repository.setPaused(destination.id, '"account"', true, signal),
  ).resolves.toMatchObject({etag: '"paused"', paused: true});
  expect(request.mock.calls[0]).toEqual([
    own,
    {
      method: 'PATCH',
      headers: {'If-Match': '"account"'},
      body: {paused: true},
      signal,
    },
  ]);
  request
    .mockRejectedValueOnce(new ApiError(404, null))
    .mockRejectedValueOnce(new ApiError(409, null));
  await expect(
    repository.ensureDestination(destination, signal),
  ).rejects.toMatchObject({status: 409});
  expect(request.mock.calls).toHaveLength(4);
});
