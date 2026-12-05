import {act, renderHook} from '@testing-library/react-native';
import type {DocumentPickerAsset} from 'expo-document-picker';

import {transferAttachment} from '../data/transferAttachment';
import {useAttachmentTransfers} from '../useAttachmentTransfers';

jest.mock('../data/transferAttachment', () => ({
  transferAttachment: jest.fn(),
}));

const put = jest.mocked(transferAttachment);
const file = {
  name: 'informe.pdf',
  uri: 'file:///informe.pdf',
  size: 10,
  lastModified: 0,
} as DocumentPickerAsset;
const linked = {
  message: {id: 'mensaje-1'},
  reservation: {
    uploadId: 'upload-1',
    method: 'PUT' as const,
    url: 'https://storage.googleapis.com/bucket/archivo?signature=synthetic',
    headers: {'x-goog-if-generation-match': '0'},
    expiresAt: '2099-01-01T00:00:00Z',
  },
};
const channel = 'channel:uno';

beforeEach(() => put.mockReset());

it('espera el ACK para subir y verifica un 412 sin repetir el PUT', async () => {
  let acknowledge: (value: typeof linked) => void = () => undefined;
  const bind = jest.fn(
    () =>
      new Promise<typeof linked>(resolve => {
        acknowledge = resolve;
      }),
  );
  const onLinked = jest.fn();
  const notify = jest.fn();
  const checker = {
    checkAttachment: jest
      .fn()
      .mockResolvedValueOnce('pending')
      .mockResolvedValueOnce('confirmed'),
  };
  put.mockResolvedValueOnce('verify');
  const {result} = await renderHook(() =>
    useAttachmentTransfers(checker, notify),
  );

  await act(async () => {
    result.current(channel, bind)?.start(file, onLinked);
    result.current(channel, bind)?.start(file, onLinked);
  });
  expect(bind).toHaveBeenCalledTimes(1);
  expect(put).not.toHaveBeenCalled();
  expect(onLinked).not.toHaveBeenCalled();
  expect(result.current('channel:otro', bind)?.progress).toBeUndefined();

  await act(async () => acknowledge(linked));
  expect(onLinked).toHaveBeenCalledTimes(1);
  expect(checker.checkAttachment).toHaveBeenCalledWith('upload-1', 'mensaje-1');
  expect(result.current(channel, bind)?.progress?.action?.label).toBe(
    'Verificar archivo',
  );

  await act(async () => result.current(channel, bind)?.progress?.action?.run());
  expect(put).toHaveBeenCalledTimes(1);
  expect(result.current(channel, bind)?.progress).toBeUndefined();
  expect(notify).toHaveBeenCalledWith('Archivo confirmado.');
});

it('reintenta una carga interrumpida con la misma reserva y sin enviar otro mensaje', async () => {
  const bind = jest.fn().mockResolvedValue(linked);
  const checker = {checkAttachment: jest.fn()};
  const notify = jest.fn();
  put.mockResolvedValueOnce('retry').mockResolvedValueOnce('uploaded');
  const {result} = await renderHook(() =>
    useAttachmentTransfers(checker, notify),
  );

  await act(async () => result.current(channel, bind)?.start(file, jest.fn()));
  expect(result.current(channel, bind)?.progress?.action?.label).toBe(
    'Reintentar carga',
  );
  await act(async () => result.current(channel, bind)?.progress?.action?.run());
  expect(bind).toHaveBeenCalledTimes(1);
  expect(put).toHaveBeenNthCalledWith(
    2,
    linked.reservation,
    file,
    expect.any(AbortSignal),
  );
  expect(notify).toHaveBeenCalledWith(
    'Archivo cargado. Esperando confirmación.',
  );
});

it('verifica un vencimiento y cierra la recuperación sin crear otra reserva', async () => {
  const bind = jest.fn().mockResolvedValue(linked);
  const checker = {checkAttachment: jest.fn().mockResolvedValueOnce('closed')};
  put.mockResolvedValueOnce('expired');
  const {result} = await renderHook(() =>
    useAttachmentTransfers(checker, jest.fn()),
  );

  await act(async () => result.current(channel, bind)?.start(file, jest.fn()));
  expect(checker.checkAttachment).toHaveBeenCalledWith('upload-1', 'mensaje-1');
  expect(result.current(channel, bind)?.progress?.message).toMatch(
    /reserva se cerró/,
  );
  expect(result.current(channel, bind)?.progress?.action).toBeUndefined();
  expect(bind).toHaveBeenCalledTimes(1);
});

it('mantiene requestId y nonce si se pierde el ACK del enlace', async () => {
  const bind = jest
    .fn()
    .mockRejectedValueOnce(new Error('se perdió el ACK'))
    .mockResolvedValueOnce(linked);
  const checker = {checkAttachment: jest.fn()};
  put.mockResolvedValueOnce('uploaded');
  const {result} = await renderHook(() =>
    useAttachmentTransfers(checker, jest.fn()),
  );

  await act(async () => result.current(channel, bind)?.start(file, jest.fn()));
  expect(result.current(channel, bind)?.progress?.action?.label).toBe(
    'Reintentar envío',
  );
  await act(async () => result.current(channel, bind)?.progress?.action?.run());
  expect(bind.mock.calls[1]).toEqual(bind.mock.calls[0]);
  expect(put).toHaveBeenCalledTimes(1);
});

it('cancela la carga y descarta su respuesta tardía', async () => {
  let finish: (value: 'uploaded') => void = () => undefined;
  const bind = jest.fn().mockResolvedValue(linked);
  const checker = {checkAttachment: jest.fn()};
  const notify = jest.fn();
  put.mockReturnValueOnce(
    new Promise(resolve => {
      finish = resolve;
    }),
  );
  const {result} = await renderHook(() =>
    useAttachmentTransfers(checker, notify),
  );

  await act(async () => result.current(channel, bind)?.start(file, jest.fn()));
  const signal = put.mock.calls[0]![2];
  expect(result.current(channel, bind)?.progress?.dismiss?.label).toBe(
    'Cancelar carga',
  );
  await act(async () =>
    result.current(channel, bind)?.progress?.dismiss?.run(),
  );
  await act(async () => finish('uploaded'));
  expect(signal.aborted).toBe(true);
  expect(notify).not.toHaveBeenCalled();
  expect(result.current(channel, bind)?.progress).toBeUndefined();
});

it('cancela el trabajo anterior cuando cambia la sesión de mensajería', async () => {
  let finish: (value: 'uploaded') => void = () => undefined;
  const bind = jest.fn().mockResolvedValue(linked);
  const checker = {checkAttachment: jest.fn()};
  const notify = jest.fn();
  put.mockReturnValueOnce(
    new Promise(resolve => {
      finish = resolve;
    }),
  );
  const {result, rerender} = await renderHook(
    ({source}: {source: typeof checker}) =>
      useAttachmentTransfers(source, notify),
    {initialProps: {source: checker}},
  );
  await act(async () => result.current(channel, bind)?.start(file, jest.fn()));
  const signal = put.mock.calls[0]![2];
  await rerender({source: {checkAttachment: jest.fn()}});
  await act(async () => finish('uploaded'));

  expect(signal.aborted).toBe(true);
  expect(result.current(channel, bind)?.progress).toBeUndefined();
  expect(notify).not.toHaveBeenCalled();
});
