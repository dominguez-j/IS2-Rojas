import {Endpoints} from '@discordia/api-client';

import {HttpAvatarThumbnailRepository} from '../data/HttpAvatarThumbnailRepository';

afterEach(() => jest.restoreAllMocks());

it.each([null, 'current-upload'])(
  'preserva la identidad %s cuando la TN carece de URL',
  async uploadId => {
    const thumbnail = {
      uploadId,
      url: null,
      expiresAt: null,
      width: null,
      height: null,
      fallbackColor: '#123456',
    };
    const request = jest.fn().mockResolvedValue(thumbnail);
    const repository = new HttpAvatarThumbnailRepository({request});

    await expect(repository.get('ana')).resolves.toEqual(thumbnail);
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith(
      Endpoints.users.avatarThumbnail('ana'),
      {auth: true},
    );
  },
);

it('propaga un error del endpoint para distinguirlo de una TN ausente', async () => {
  const error = new Error('HTTP 503');
  const request = jest.fn().mockRejectedValue(error);
  const repository = new HttpAvatarThumbnailRepository({request});

  await expect(repository.get('ana')).rejects.toBe(error);
});

it('descarga los bytes de la URL firmada y propaga fallos HTTP', async () => {
  const repository = new HttpAvatarThumbnailRepository({request: jest.fn()});
  const blob = new Blob(['thumbnail'], {type: 'image/webp'});
  const url = 'https://images.example/thumbnail?signature=example';
  const fetchImage = jest
    .spyOn(global, 'fetch')
    .mockResolvedValueOnce({ok: true, blob: async () => blob} as Response)
    .mockResolvedValueOnce({ok: false, status: 503} as Response);

  await expect(repository.download(url)).resolves.toBe(blob);
  await expect(repository.download(url)).rejects.toThrow('HTTP 503');
  expect(fetchImage).toHaveBeenNthCalledWith(1, url);
});
