import {fetch as expoFetch} from 'expo/fetch';
import {File} from 'expo-file-system';

import {putAttachment} from '../data/putAttachment.native';

jest.mock('expo/fetch', () => ({fetch: jest.fn()}));
jest.mock('expo-file-system', () => ({File: jest.fn()}));

it('envía el archivo de caché nativo como cuerpo con las cabeceras firmadas', async () => {
  jest
    .mocked(expoFetch)
    .mockResolvedValueOnce({status: 200} as Awaited<
      ReturnType<typeof expoFetch>
    >);
  const uri = 'file:///cache/informe.pdf';
  const signal = new AbortController().signal;
  const reservation = {
    uploadId: 'upload-1',
    method: 'PUT' as const,
    url: 'https://storage.googleapis.com/bucket/archivo?signature=synthetic',
    headers: {'x-goog-if-generation-match': '0'},
    expiresAt: '2099-01-01T00:00:00Z',
  };

  await expect(
    putAttachment(
      reservation,
      {uri, name: 'informe.pdf', lastModified: 0},
      signal,
    ),
  ).resolves.toBe(200);
  expect(File).toHaveBeenCalledWith(uri);
  expect(expoFetch).toHaveBeenCalledWith(reservation.url, {
    method: 'PUT',
    headers: reservation.headers,
    body: jest.mocked(File).mock.instances[0],
    credentials: 'omit',
    redirect: 'error',
    signal,
  });
});
