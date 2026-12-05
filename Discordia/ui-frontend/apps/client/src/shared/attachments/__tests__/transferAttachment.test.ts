import type {AttachmentReservation} from '@discordia/contracts';
import type {DocumentPickerAsset} from 'expo-document-picker';

import {transferAttachment} from '../data/transferAttachment';

jest.mock('../data/putAttachment', () =>
  jest.requireActual('../data/putAttachment.ts'),
);

const file = Object.assign(new Blob(['contenido']), {
  name: 'informe.pdf',
  lastModified: 0,
  webkitRelativePath: '',
});
const asset: DocumentPickerAsset = {
  file,
  uri: 'blob:fixture',
  name: file.name,
  size: file.size,
  lastModified: 0,
};
const grant = (): AttachmentReservation => ({
  uploadId: 'upload-1',
  method: 'PUT',
  url: 'https://storage.googleapis.com/bucket/archivo?signature=synthetic',
  headers: {
    'x-goog-if-generation-match': '0',
    'x-goog-content-length-range': '1,30000000',
  },
  expiresAt: new Date(Date.now() + 420_000).toISOString(),
});

afterEach(() => {
  jest.restoreAllMocks();
  jest.useRealTimers();
});

it('transfiere los bytes y las cabeceras firmadas sin enviar credenciales del Gateway', async () => {
  const fetchMock = jest
    .spyOn(globalThis, 'fetch')
    .mockResolvedValueOnce({status: 200} as Response);
  const reservation = grant();
  await expect(
    transferAttachment(reservation, asset, new AbortController().signal),
  ).resolves.toBe('uploaded');
  expect(fetchMock).toHaveBeenCalledWith(reservation.url, {
    method: 'PUT',
    headers: reservation.headers,
    body: file,
    credentials: 'omit',
    redirect: 'error',
    signal: expect.any(AbortSignal),
  });
});

it.each([
  [412, 'verify'],
  [500, 'retry'],
  [429, 'retry'],
  [403, 'denied'],
  [400, 'denied'],
])('interpreta HTTP %s como %s', async (status, outcome) => {
  jest.spyOn(globalThis, 'fetch').mockResolvedValueOnce({status} as Response);
  await expect(
    transferAttachment(grant(), asset, new AbortController().signal),
  ).resolves.toBe(outcome);
});

it('impide peticiones tras el vencimiento o a otro origen y no reenvía un bearer recibido', async () => {
  const fetchMock = jest.spyOn(globalThis, 'fetch');
  const signal = new AbortController().signal;
  await expect(
    transferAttachment(
      {...grant(), expiresAt: '2000-01-01T00:00:00Z'},
      asset,
      signal,
    ),
  ).resolves.toBe('expired');
  await expect(
    transferAttachment(
      {...grant(), url: 'https://otro.example/archivo'},
      asset,
      signal,
    ),
  ).resolves.toBe('denied');
  await expect(
    transferAttachment(
      {...grant(), headers: {Authorization: 'synthetic'}},
      asset,
      signal,
    ),
  ).resolves.toBe('denied');
  expect(fetchMock).not.toHaveBeenCalled();
});

it('distingue un fallo de red de una cancelación de la persona usuaria', async () => {
  const abort = new AbortController();
  const fetchMock = jest
    .spyOn(globalThis, 'fetch')
    .mockRejectedValueOnce(new Error('offline'))
    .mockImplementationOnce(async (_, options) => {
      return new Promise<Response>((_, reject) => {
        options?.signal?.addEventListener('abort', () =>
          reject(new Error('aborted')),
        );
      });
    });
  await expect(transferAttachment(grant(), asset, abort.signal)).resolves.toBe(
    'retry',
  );
  const pending = transferAttachment(grant(), asset, abort.signal);
  abort.abort();
  await expect(pending).resolves.toBe('cancelled');
  expect(fetchMock).toHaveBeenCalledTimes(2);
});

it('acota la espera del PUT', async () => {
  jest.useFakeTimers();
  jest.spyOn(globalThis, 'fetch').mockImplementationOnce(
    async (_, options) =>
      new Promise<Response>((_, reject) => {
        options?.signal?.addEventListener('abort', () =>
          reject(new Error('aborted')),
        );
      }),
  );
  const pending = transferAttachment(
    grant(),
    asset,
    new AbortController().signal,
  );
  await jest.advanceTimersByTimeAsync(120_000);
  await expect(pending).resolves.toBe('retry');
});
