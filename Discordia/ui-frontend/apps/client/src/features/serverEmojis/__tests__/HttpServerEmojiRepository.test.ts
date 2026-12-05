import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  EMOJI_CAPACITY_EXCEEDED_TYPE,
  EMOJI_IMAGE_FORMAT_TYPE,
  EMOJI_IMAGE_TOO_LARGE_TYPE,
  EMOJI_NAME_TAKEN_TYPE,
} from '@discordia/contracts';
import type {
  EmojiUploadResponse,
  ServerEmojiResponse,
} from '@discordia/contracts';

import {HttpServerEmojiRepository} from '../data/HttpServerEmojiRepository';
import {ServerEmojiError} from '../model/ServerEmojiErrors';
import type {EmojiUploadFile} from '../model/ServerEmojiModel';

const SERVER_ID = 'server-1';
const BLOB = new Blob(['gif'], {type: 'image/gif'});
const FILE: EmojiUploadFile = {
  uri: 'blob:party',
  fileName: 'party.gif',
  mimeType: 'image/gif',
  sizeBytes: 2048,
  blob: BLOB,
};
const EMOJI: ServerEmojiResponse = {
  emojiId: 'e-1',
  name: 'party',
  status: 'PENDING',
  imageUrl: null,
  available: false,
  rejectionReason: null,
  createdBy: 'mateo',
  createdAt: '2026-11-04T12:00:00Z',
};
const TICKET: EmojiUploadResponse = {
  emoji: EMOJI,
  upload: {
    url: 'https://storage.test/signed',
    method: 'PUT',
    headers: {'Content-Type': 'image/gif', 'x-goog-if-generation-match': '0'},
    expiresAt: '2026-11-04T12:10:00Z',
  },
};

function setup(uploadStatus = 200) {
  const request = jest.fn();
  const fetchFn = jest.fn(
    async () => ({ok: uploadStatus < 300, status: uploadStatus}) as Response,
  );
  const repository = new HttpServerEmojiRepository(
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

describe('HttpServerEmojiRepository', () => {
  it('lista el catálogo con estado, imagen firmada y capacidad', async () => {
    const {request, repository} = setup();
    request.mockResolvedValue({
      emojis: [
        {
          ...EMOJI,
          status: 'AVAILABLE',
          imageUrl: 'https://signed/get',
          available: true,
        },
      ],
      used: 1,
      capacity: 50,
      canManage: false,
    });

    await expect(repository.listEmojis(SERVER_ID)).resolves.toEqual({
      emojis: [
        {
          id: 'e-1',
          name: 'party',
          status: 'AVAILABLE',
          imageUrl: 'https://signed/get',
          available: true,
          rejectionReason: null,
        },
      ],
      used: 1,
      capacity: 50,
      canManage: false,
    });
    expect(request).toHaveBeenCalledWith(Endpoints.servers.emojis(SERVER_ID));
  });

  it('reserva el emoji y sube el archivo con la URL firmada, sin token', async () => {
    const {request, fetchFn, repository} = setup();
    request.mockResolvedValue(TICKET);

    const emoji = await repository.uploadEmoji(SERVER_ID, ' party ', FILE);

    expect(request).toHaveBeenCalledWith(Endpoints.servers.emojis(SERVER_ID), {
      method: 'POST',
      body: {name: 'party', contentType: 'image/gif', sizeBytes: 2048},
    });
    expect(fetchFn).toHaveBeenCalledWith('https://storage.test/signed', {
      method: 'PUT',
      headers: TICKET.upload.headers,
      body: BLOB,
    });
    expect(emoji).toMatchObject({id: 'e-1', status: 'PENDING', imageUrl: null});
  });

  it('avisa si el bucket rechaza la subida', async () => {
    const {request, repository} = setup(412);
    request.mockResolvedValue(TICKET);

    await expect(
      repository.uploadEmoji(SERVER_ID, 'party', FILE),
    ).rejects.toThrow(/No se pudo subir la imagen/);
  });

  it('no sube nada si server-service rechaza el pedido', async () => {
    const {request, fetchFn, repository} = setup();
    request.mockRejectedValue(problem(409, EMOJI_CAPACITY_EXCEEDED_TYPE));

    await expect(
      repository.uploadEmoji(SERVER_ID, 'party', FILE),
    ).rejects.toThrow(/lugares libres/);
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it.each([
    [problem(409, EMOJI_NAME_TAKEN_TYPE), /Ya hay un emoji/],
    [problem(422, EMOJI_IMAGE_FORMAT_TYPE), /PNG, WebP o GIF/],
    [problem(413, EMOJI_IMAGE_TOO_LARGE_TYPE), /5 MB/],
    [problem(422), /Nombre inválido/],
    [problem(403), /No tenés permiso/],
    [problem(503), /No se pueden guardar imágenes/],
  ])('traduce el rechazo del pedido (%#)', async (error, message) => {
    const {request, repository} = setup();
    request.mockRejectedValue(error);

    const failure = repository.uploadEmoji(SERVER_ID, 'party', FILE);

    await expect(failure).rejects.toBeInstanceOf(ServerEmojiError);
    await expect(failure).rejects.toThrow(message);
  });

  it('elimina por id y traduce la falta de permiso', async () => {
    const {request, repository} = setup();
    request
      .mockResolvedValueOnce(undefined)
      .mockRejectedValueOnce(problem(403));

    await repository.deleteEmoji(SERVER_ID, 'e-1');
    expect(request).toHaveBeenCalledWith(
      Endpoints.servers.emoji(SERVER_ID, 'e-1'),
      {
        method: 'DELETE',
      },
    );
    await expect(repository.deleteEmoji(SERVER_ID, 'e-1')).rejects.toThrow(
      /No tenés permiso/,
    );
  });
});
