import {
  ApiClient,
  ApiError,
  InvalidRefreshTokenError,
} from '@discordia/api-client';

import {
  attachmentDownloadErrorMessage,
  requestAttachmentDownload,
} from '../data/requestAttachmentDownload';

const url =
  'https://storage.googleapis.com/bucket/archivo.pdf?generation=12&X-Goog-Signature=synthetic';
const id = '55555555-5555-4555-8555-555555555555';

function clientWith(response: {ok: boolean; status: number; body: unknown}) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: response.ok,
    status: response.status,
    headers: new Headers({'content-type': 'application/json'}),
    json: async () => response.body,
    text: async () => JSON.stringify(response.body),
  });
  return {
    client: new ApiClient({
      baseUrl: 'https://gateway.example',
      fetchFn,
      tokenStore: {
        getAccessToken: () => 'session-token',
        getRefreshToken: async () => null,
        setTokens: async () => undefined,
        clear: async () => undefined,
      },
    }),
    fetchFn,
  };
}

it('pide al Gateway una URL de descarga autorizada y conserva la firma exacta', async () => {
  const {client, fetchFn} = clientWith({
    ok: true,
    status: 200,
    body: {url, expires_in: 300},
  });
  const {signal} = new AbortController();
  await expect(requestAttachmentDownload(client, id, signal)).resolves.toBe(
    url,
  );
  expect(fetchFn).toHaveBeenCalledTimes(1);
  expect(fetchFn).toHaveBeenCalledWith(
    'https://gateway.example/api/v1/attachments/' + id + '/download',
    expect.objectContaining({
      method: 'GET',
      headers: {Authorization: 'Bearer session-token'},
      signal,
    }),
  );
});

it.each([
  {url: 'https://other.example/download', expires_in: 300},
  {url: 'http://storage.googleapis.com/bucket/file', expires_in: 300},
  {url: 'https://actor@storage.googleapis.com/bucket/file', expires_in: 300},
  {url, expires_in: 0},
  {url},
])('rechaza autorizaciones de descarga inválidas', async body => {
  const {client} = clientWith({ok: true, status: 200, body});
  await expect(
    requestAttachmentDownload(client, id, new AbortController().signal),
  ).rejects.toThrow();
});

it.each([
  [new ApiError(409, {code: 'UPLOAD_PENDING'}), 'todavía no está disponible'],
  [new ApiError(403, {code: 'FORBIDDEN'}), 'No tenés permiso'],
  [new ApiError(404, {code: 'NOT_FOUND'}), 'ya no está disponible'],
  [new ApiError(404, {error: 'Not Found'}), 'No se pudo iniciar la descarga'],
  [
    new ApiError(503, {code: 'DOWNLOAD_UNAVAILABLE'}),
    'No se pudo iniciar la descarga',
  ],
  [new InvalidRefreshTokenError(401, null), 'Iniciá sesión de nuevo'],
  [new Error('offline'), 'No se pudo iniciar la descarga'],
] as const)('traduce el error de descarga %s', (error, message) => {
  expect(attachmentDownloadErrorMessage(error)).toContain(message);
});
