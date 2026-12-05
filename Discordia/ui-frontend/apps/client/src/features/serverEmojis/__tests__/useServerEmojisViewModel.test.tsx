import {act, renderHook} from '@testing-library/react-native';

import type {
  EmojiUploadFile,
  ServerEmoji,
  ServerEmojiCatalog,
} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';
import {useServerEmojisViewModel} from '../viewmodel/useServerEmojisViewModel';

const FILE: EmojiUploadFile = {
  uri: 'file:///cat.gif',
  fileName: 'cat.gif',
  mimeType: 'image/gif',
  sizeBytes: 2048,
  blob: new Blob(['gif'], {type: 'image/gif'}),
};
const PENDING: ServerEmoji = {
  id: 'e-3',
  name: 'cat',
  status: 'PENDING',
  imageUrl: null,
  available: false,
  rejectionReason: null,
};

function catalog(emojis: ServerEmoji[]): ServerEmojiCatalog {
  return {emojis, used: emojis.length, capacity: 50, canManage: true};
}

function repositoryMock(): jest.Mocked<ServerEmojiRepository> {
  return {
    listEmojis: jest.fn().mockResolvedValue(catalog([])),
    uploadEmoji: jest.fn().mockResolvedValue(PENDING),
    deleteEmoji: jest.fn().mockResolvedValue(undefined),
  };
}

/** Avanza la consulta periódica y deja resolver la respuesta del catálogo. */
async function tick(ms: number) {
  await act(async () => {
    jest.advanceTimersByTime(ms);
  });
  await act(async () => {});
}

async function uploadCat(repository: jest.Mocked<ServerEmojiRepository>) {
  const hook = await renderHook(() =>
    useServerEmojisViewModel({
      serverId: 'server-1',
      repository,
      pickImage: async () => ({ok: true, file: FILE}),
      pollMs: 1000,
      pollTimeoutMs: 5000,
    }),
  );
  await act(async () => {});
  await act(async () => hook.result.current.chooseImage());
  await act(async () => hook.result.current.upload());
  return hook;
}

describe('useServerEmojisViewModel (espera de la validación)', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  it('consulta el catálogo mientras el emoji está pendiente y avisa cuando queda listo', async () => {
    const repository = repositoryMock();
    const hook = await uploadCat(repository);
    expect(hook.result.current.visible.map(emoji => emoji.status)).toEqual([
      'PENDING',
    ]);

    repository.listEmojis.mockResolvedValue(
      catalog([
        {
          ...PENDING,
          status: 'AVAILABLE',
          imageUrl: 'https://signed/cat',
          available: true,
        },
      ]),
    );
    await tick(1000);

    expect(hook.result.current.success).toBe('Emoji :cat: listo para usar.');
    expect(hook.result.current.visible[0]?.imageUrl).toBe('https://signed/cat');
  });

  it('avisa el motivo cuando el servicio de imágenes lo rechaza', async () => {
    const repository = repositoryMock();
    const hook = await uploadCat(repository);

    repository.listEmojis.mockResolvedValue(
      catalog([
        {
          ...PENDING,
          status: 'REJECTED',
          rejectionReason: 'INVALID_IMAGE_FORMAT',
        },
      ]),
    );
    await tick(1000);

    expect(hook.result.current.error).toBe(
      'No se pudo cargar :cat:: el archivo no es una imagen PNG, WebP o GIF real.',
    );
  });

  it('deja de consultar después del tope de espera', async () => {
    const repository = repositoryMock();
    repository.listEmojis.mockResolvedValue(catalog([PENDING]));
    await uploadCat(repository);
    repository.listEmojis.mockClear();

    await tick(6000);
    const callsUntilTimeout = repository.listEmojis.mock.calls.length;
    await tick(10_000);

    expect(callsUntilTimeout).toBeGreaterThan(0);
    expect(repository.listEmojis.mock.calls.length).toBe(callsUntilTimeout);
  });
});
