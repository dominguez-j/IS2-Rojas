import {pickAvatarImage} from '@discordia/design-system';
import type {PickedAvatarImage} from '@discordia/design-system';

import {pickServerIconImage} from '../model/pickServerIconImage';

jest.mock('@discordia/design-system', () => ({
  ...jest.requireActual('@discordia/design-system'),
  pickAvatarImage: jest.fn(),
}));

function select(bytes: Uint8Array<ArrayBuffer>) {
  const image: PickedAvatarImage = {
    uri: 'file:///icon.jpg',
    fileName: 'icon.jpg',
    mimeType: 'image/jpeg',
    blob: new Blob([bytes]),
    width: 1,
    height: 1,
  };
  jest.mocked(pickAvatarImage).mockImplementationOnce(async validate => {
    const reason = await validate?.(image);
    return reason ? {ok: false, reason} : {ok: true, image};
  });
}

const jpeg = 'ffd8ffc0000b080001000101011100ffda0008010100003f0000ffd9';

it('ofrece recortar un JPEG valido', async () => {
  select(Uint8Array.from(Buffer.from(jpeg, 'hex')));
  await expect(pickServerIconImage()).resolves.toMatchObject({
    status: 'picked',
    crop: {width: 1, height: 1, centerX: 5000, centerY: 5000, radius: 10000},
  });
});

it('rechaza un falso JPEG antes del recorte', async () => {
  select(Uint8Array.of(0, 1, 2));
  await expect(pickServerIconImage()).resolves.toMatchObject({
    status: 'error',
    message: expect.stringContaining('PNG, JPG o WEBP'),
  });
});

it('rechaza dimensiones codificadas que exceden el limite vigente', async () => {
  const bytes = Buffer.from(jpeg, 'hex');
  bytes.writeUInt16BE(8193, 9);
  select(Uint8Array.from(bytes));
  await expect(pickServerIconImage()).resolves.toMatchObject({
    status: 'error',
    message: expect.stringContaining('8192'),
  });
});

it('conserva el limite de peso del selector', async () => {
  jest.mocked(pickAvatarImage).mockResolvedValueOnce({
    ok: false,
    reason: 'file-too-large',
  });
  await expect(pickServerIconImage()).resolves.toMatchObject({
    status: 'error',
    message: expect.stringContaining('5 MB'),
  });
});
