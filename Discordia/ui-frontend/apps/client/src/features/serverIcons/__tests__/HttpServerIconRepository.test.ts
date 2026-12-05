import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  SERVER_ICON_CROP_TYPE,
  SERVER_ICON_IMAGE_FORMAT_TYPE,
  SERVER_ICON_IMAGE_TOO_LARGE_TYPE,
} from '@discordia/contracts';
import type {
  ServerIconResponse,
  ServerIconUploadResponse,
} from '@discordia/contracts';

import {HttpServerIconRepository} from '../data/HttpServerIconRepository';
import {ServerIconError} from '../model/ServerIconModel';

const SERVER_ID = 'server-1';
const CROP = {
  width: 512,
  height: 256,
  centerX: 5000,
  centerY: 5000,
  radius: 8000,
};
const BLOB = new Blob(['png'], {type: 'image/png'});
const ICON: ServerIconResponse = {
  serverId: SERVER_ID,
  uploadId: 'u-1',
  imageUrl: 'https://signed/original',
  thumbnailUrl: 'https://signed/thumb',
  crop: CROP,
  urlsExpireAt: '2026-11-21T13:00:00Z',
};
const TICKET: ServerIconUploadResponse = {
  uploadId: 'u-2',
  status: 'PENDING',
  upload: {
    url: 'https://storage.test/signed',
    method: 'PUT',
    headers: {'Content-Type': 'image/png', 'x-goog-if-generation-match': '0'},
    expiresAt: '2026-11-21T12:10:00Z',
  },
};

function setup(uploadStatus = 200) {
  const request = jest.fn();
  const fetchFn = jest.fn(
    async () => ({ok: uploadStatus < 300, status: uploadStatus}) as Response,
  );
  const repository = new HttpServerIconRepository(
    {request} as unknown as ApiClient,
    fetchFn,
  );
  return {request, fetchFn, repository};
}

function problem(status: number, type = 'about:blank') {
  return new ApiError(status, {
    type,
    title: '',
    status,
    detail: '',
    instance: '',
    timestamp: '',
  });
}

describe('HttpServerIconRepository', () => {
  it('lista los íconos con su vencimiento', async () => {
    const {request, repository} = setup();
    request.mockResolvedValue({icons: [ICON]});

    const icons = await repository.listIcons();

    expect(request).toHaveBeenCalledWith(Endpoints.servers.icons);
    expect(icons).toEqual([
      {
        serverId: SERVER_ID,
        uploadId: 'u-1',
        imageUrl: 'https://signed/original',
        thumbnailUrl: 'https://signed/thumb',
        crop: CROP,
        expiresAt: Date.parse('2026-11-21T13:00:00Z'),
      },
    ]);
  });

  it('devuelve null cuando el servidor no tiene ícono (204)', async () => {
    const {request, repository} = setup();
    request.mockResolvedValue(undefined);

    await expect(repository.getIcon(SERVER_ID)).resolves.toBeNull();
    expect(request).toHaveBeenCalledWith(Endpoints.servers.icon(SERVER_ID));
  });

  it('reserva la carga con el recorte y sube el archivo sin el token del gateway', async () => {
    const {request, fetchFn, repository} = setup();
    request.mockResolvedValue(TICKET);

    const uploadId = await repository.uploadIcon(SERVER_ID, {
      mimeType: 'image/png',
      blob: BLOB,
      crop: CROP,
    });

    expect(uploadId).toBe('u-2');
    expect(request).toHaveBeenCalledWith(
      Endpoints.servers.iconUploads(SERVER_ID),
      {
        method: 'POST',
        body: {contentType: 'image/png', sizeBytes: BLOB.size, crop: CROP},
      },
    );
    expect(fetchFn).toHaveBeenCalledWith('https://storage.test/signed', {
      method: 'PUT',
      headers: TICKET.upload.headers,
      body: BLOB,
    });
  });

  it('traduce los rechazos de la carga y del bucket', async () => {
    const cases: [ApiError, RegExp][] = [
      [problem(422, SERVER_ICON_IMAGE_FORMAT_TYPE), /PNG, JPG o WEBP/],
      [problem(413, SERVER_ICON_IMAGE_TOO_LARGE_TYPE), /5 MB/],
      [problem(422, SERVER_ICON_CROP_TYPE), /recorte/],
      [problem(403), /propietario/],
      [problem(503), /en este momento/],
    ];
    for (const [error, message] of cases) {
      const {request, repository} = setup();
      request.mockRejectedValue(error);
      const upload = repository.uploadIcon(SERVER_ID, {
        mimeType: 'image/png',
        blob: BLOB,
        crop: CROP,
      });
      await expect(upload).rejects.toBeInstanceOf(ServerIconError);
      await expect(upload).rejects.toThrow(message);
    }

    const expired = setup(403);
    expired.request.mockResolvedValue(TICKET);
    await expect(
      expired.repository.uploadIcon(SERVER_ID, {
        mimeType: 'image/png',
        blob: BLOB,
        crop: CROP,
      }),
    ).rejects.toThrow(/venció/);
  });

  it('consulta el estado, cambia el recorte y quita el ícono', async () => {
    const {request, repository} = setup();
    request
      .mockResolvedValueOnce({
        uploadId: 'u-2',
        status: 'REJECTED',
        current: false,
        thumbnailState: 'PENDING',
        rejectionReason: 'INVALID_IMAGE',
      })
      .mockResolvedValueOnce(ICON)
      .mockResolvedValueOnce(undefined);

    await expect(repository.getUploadState(SERVER_ID, 'u-2')).resolves.toEqual({
      status: 'REJECTED',
      current: false,
      rejectionReason: 'INVALID_IMAGE',
    });
    await expect(
      repository.updateCrop(SERVER_ID, 'u-1', CROP),
    ).resolves.toMatchObject({
      uploadId: 'u-1',
    });
    await repository.removeIcon(SERVER_ID);

    expect(request).toHaveBeenNthCalledWith(
      1,
      Endpoints.servers.iconUpload(SERVER_ID, 'u-2'),
    );
    expect(request).toHaveBeenNthCalledWith(
      2,
      Endpoints.servers.icon(SERVER_ID),
      {
        method: 'PATCH',
        body: {uploadId: 'u-1', crop: CROP},
      },
    );
    expect(request).toHaveBeenNthCalledWith(
      3,
      Endpoints.servers.icon(SERVER_ID),
      {
        method: 'DELETE',
      },
    );
  });

  it('avisa que el ícono cambió si el recorte apunta a uno que ya no es el vigente', async () => {
    const {request, repository} = setup();
    request.mockRejectedValue(problem(404));

    await expect(repository.updateCrop(SERVER_ID, 'old', CROP)).rejects.toThrow(
      /cambió/,
    );
  });
});
