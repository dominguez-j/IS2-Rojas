import * as ImagePicker from 'expo-image-picker';
import {Image} from 'react-native';

import {pickAvatarImage} from '../pickAvatarImage.native';

jest.mock('expo-image-picker', () => ({launchImageLibraryAsync: jest.fn()}));

const asset = {
  uri: 'file:///avatar.jpg',
  fileName: 'avatar.jpg',
  mimeType: 'image/jpeg',
  width: 600,
  height: 800,
};

beforeEach(() => {
  jest.mocked(ImagePicker.launchImageLibraryAsync).mockResolvedValue({
    canceled: false,
    assets: [asset],
  });
});

afterEach(() => jest.restoreAllMocks());

it('valida el Blob que llegó del archivo y conserva sus dimensiones de presentación', async () => {
  const blob = new Blob(['foto']);
  jest
    .spyOn(global, 'fetch')
    .mockResolvedValue({blob: async () => blob} as Response);
  const getSize = jest.spyOn(Image, 'getSize').mockImplementation(async () => ({
    width: 800,
    height: 600,
  }));
  const validate = jest.fn(async () => null);

  const result = await pickAvatarImage(validate);

  expect(validate).toHaveBeenCalledWith({blob, mimeType: 'image/jpeg'});
  expect(getSize).toHaveBeenCalledWith(asset.uri);
  expect(result).toEqual({
    ok: true,
    image: {...asset, blob},
  });
});

it('evita cargar la imagen nativa si falla la validación estructural', async () => {
  const blob = new Blob(['no es una foto']);
  jest
    .spyOn(global, 'fetch')
    .mockResolvedValue({blob: async () => blob} as Response);
  const getSize = jest.spyOn(Image, 'getSize');
  const validate = jest.fn(async () => 'unsupported-format' as const);

  expect(await pickAvatarImage(validate)).toEqual({
    ok: false,
    reason: 'unsupported-format',
  });
  expect(getSize).not.toHaveBeenCalled();
});
