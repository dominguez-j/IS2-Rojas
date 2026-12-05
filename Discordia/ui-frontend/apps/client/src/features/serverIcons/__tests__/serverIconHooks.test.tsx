import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {ServerSummary} from '../../server/model/ServerModel';
import type {ServerIcon} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';
import {notifyServerIconChanged} from '../model/serverIconChanges';
import {
  getServerIconPreviews,
  showServerIconPreview,
} from '../model/serverIconPreviews';
import {useServerIconSettings} from '../viewmodel/useServerIconSettings';
import {useServerIconsInSummaries} from '../viewmodel/useServerIconsInSummaries';

const CROP = {
  width: 100,
  height: 100,
  centerX: 5000,
  centerY: 5000,
  radius: 10000,
};

function icon(
  serverId: string,
  overrides: Partial<ServerIcon> = {},
): ServerIcon {
  return {
    serverId,
    uploadId: `u-${serverId}`,
    imageUrl: null,
    thumbnailUrl: `https://thumb/${serverId}`,
    crop: CROP,
    expiresAt: Date.now() + 3_600_000,
    ...overrides,
  };
}

function repository(
  overrides: Partial<ServerIconRepository> = {},
): ServerIconRepository {
  return {
    listIcons: jest.fn().mockResolvedValue([]),
    getIcon: jest.fn().mockResolvedValue(null),
    uploadIcon: jest.fn().mockResolvedValue('u-new'),
    getUploadState: jest.fn().mockResolvedValue({
      status: 'APPROVED',
      current: true,
      rejectionReason: null,
    }),
    updateCrop: jest.fn(),
    removeIcon: jest.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

const server = (id: string): ServerSummary => ({
  id,
  name: id,
  label: id.slice(0, 2),
  color: '#123456',
  ownerUsername: 'mateo',
});

describe('useServerIconsInSummaries', () => {
  it('completa los servidores con su miniatura y recorte, y recarga ante un aviso', async () => {
    const listIcons = jest
      .fn()
      .mockResolvedValueOnce([icon('a')])
      .mockResolvedValueOnce([
        icon('a'),
        icon('b', {thumbnailUrl: null, imageUrl: 'https://orig/b'}),
      ]);
    const repo = repository({listIcons});
    const servers = [server('a'), server('b')];

    const {result} = await renderHook(() =>
      useServerIconsInSummaries(repo, servers),
    );

    await waitFor(() =>
      expect(result.current[0]?.photo).toBe('https://thumb/a'),
    );
    expect(result.current[0]?.photoCrop).toEqual(CROP);
    expect(result.current[1]?.photo).toBeUndefined();

    await act(async () => notifyServerIconChanged('b'));

    await waitFor(() =>
      expect(result.current[1]?.photo).toBe('https://orig/b'),
    );
    expect(listIcons).toHaveBeenCalledTimes(2);
  });

  it('recupera la vista previa al montar la lista y espera la URL del intento aprobado', async () => {
    const listIcons = jest.fn().mockResolvedValue([]);
    const repo = repository({listIcons});
    const servers = [server('a')];
    const crop = {...CROP, radius: 5000};
    const preview = showServerIconPreview(
      'ana',
      'a',
      'file:///icon.jpg',
      crop,
      new Blob(['x']),
    );

    try {
      const {result} = await renderHook(() =>
        useServerIconsInSummaries(repo, servers, 'ana'),
      );
      expect(result.current[0]).toMatchObject({
        photo: 'file:///icon.jpg',
        photoCrop: crop,
      });
      const other = await renderHook(() =>
        useServerIconsInSummaries(null, servers, 'otro'),
      );
      expect(other.result.current[0]?.photo).toBeUndefined();

      await act(async () => {
        preview.approve('u-a');
        notifyServerIconChanged('a');
      });
      expect(result.current[0]?.photo).toBe('file:///icon.jpg');

      listIcons.mockResolvedValue([icon('a')]);
      await act(async () => notifyServerIconChanged('a'));
      expect(result.current[0]).toMatchObject({
        photo: 'https://thumb/a',
        photoCrop: CROP,
      });
      expect(getServerIconPreviews('ana')).toEqual({});
    } finally {
      await act(async () => preview.clear());
    }
  });

  it('retira la vista previa del intento fallido sin borrar una carga posterior', async () => {
    const repo = repository();
    const servers = [server('a')];
    const blob = new Blob(['x']);
    const previous = showServerIconPreview(
      'ana',
      'a',
      'file:///first.jpg',
      CROP,
      blob,
    );
    const current = showServerIconPreview(
      'ana',
      'a',
      'file:///next.jpg',
      CROP,
      blob,
    );

    try {
      const {result} = await renderHook(() =>
        useServerIconsInSummaries(repo, servers, 'ana'),
      );
      await act(async () => previous.clear());
      expect(result.current[0]?.photo).toBe('file:///next.jpg');
      await act(async () => current.clear());
      expect(result.current[0]?.photo).toBeUndefined();
    } finally {
      await act(async () => current.clear());
    }
  });

  it('sin servidores ni repository no pide íconos', async () => {
    const repo = repository();

    const {result} = await renderHook(() =>
      useServerIconsInSummaries(repo, []),
    );
    await renderHook(() => useServerIconsInSummaries(null, [server('a')]));

    expect(result.current).toEqual([]);
    expect(repo.listIcons).not.toHaveBeenCalled();
  });
});

describe('useServerIconSettings', () => {
  it('sube el ícono, espera la aprobación y avisa el cambio', async () => {
    const approved = icon('s', {imageUrl: 'https://orig/s'});
    const getIcon = jest
      .fn()
      .mockResolvedValueOnce(null)
      .mockResolvedValueOnce(approved);
    const repo = repository({getIcon});
    const listener = jest.fn();
    const {subscribeToServerIconChanges} = jest.requireActual(
      '../model/serverIconChanges',
    );
    const unsubscribe = subscribeToServerIconChanges(listener);

    const {result} = await renderHook(() => useServerIconSettings(repo, 's'));
    let outcome: unknown;
    await act(async () => {
      outcome = await result.current.apply({
        kind: 'upload',
        image: {mimeType: 'image/png', blob: new Blob(['x']), crop: CROP},
      });
    });

    expect(outcome).toEqual({status: 'applied'});
    expect(result.current.icon).toEqual(approved);
    expect(listener).toHaveBeenCalledWith('s');
    unsubscribe();
  });

  it('informa el rechazo del servicio de imágenes y los errores del repository', async () => {
    const repo = repository({
      getUploadState: jest.fn().mockResolvedValue({
        status: 'REJECTED',
        current: false,
        rejectionReason: 'X',
      }),
    });
    const {result} = await renderHook(() => useServerIconSettings(repo, 's'));

    let rejected: unknown;
    await act(async () => {
      rejected = await result.current.apply({
        kind: 'upload',
        image: {mimeType: 'image/png', blob: new Blob(['x']), crop: CROP},
      });
    });
    expect(rejected).toEqual({
      status: 'failed',
      message: expect.stringMatching(/rechazada/),
    });

    (repo.removeIcon as jest.Mock).mockRejectedValueOnce(new Error('red'));
    let failed: unknown;
    await act(async () => {
      failed = await result.current.apply({kind: 'remove'});
    });
    expect(failed).toEqual({
      status: 'failed',
      message: expect.stringMatching(/No se pudo/),
    });
  });

  it('cambia el recorte y quita el ícono', async () => {
    const current = icon('s', {imageUrl: 'https://orig/s'});
    const recropped = {...current, crop: {...CROP, radius: 5000}};
    const repo = repository({
      getIcon: jest.fn().mockResolvedValue(current),
      updateCrop: jest.fn().mockResolvedValue(recropped),
    });
    const {result} = await renderHook(() => useServerIconSettings(repo, 's'));
    await waitFor(() => expect(result.current.icon).toEqual(current));

    await act(async () => {
      await result.current.apply({
        kind: 'crop',
        uploadId: current.uploadId,
        crop: recropped.crop,
      });
    });
    expect(result.current.icon).toEqual(recropped);
    expect(repo.updateCrop).toHaveBeenCalledWith(
      's',
      current.uploadId,
      recropped.crop,
    );

    await act(async () => {
      await result.current.apply({kind: 'remove'});
    });
    expect(result.current.icon).toBeNull();
    expect(repo.removeIcon).toHaveBeenCalledWith('s');
  });
});
