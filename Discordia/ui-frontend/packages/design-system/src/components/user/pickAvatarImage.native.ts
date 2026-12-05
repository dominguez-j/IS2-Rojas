import * as ImagePicker from 'expo-image-picker';
import {Image} from 'react-native';

import {avatarContentType, isSupportedAvatarSize} from './AvatarImagePicker';
import type {
  AvatarSelectionValidator,
  PickAvatarImageResult,
} from './AvatarImagePicker';

export async function pickAvatarImage(
  validate?: AvatarSelectionValidator,
): Promise<PickAvatarImageResult> {
  const result = await ImagePicker.launchImageLibraryAsync({
    mediaTypes: ['images'],
    legacy: true,
    allowsEditing: false,
    quality: 1,
  });
  if (result.canceled || !result.assets[0])
    return {ok: false, reason: 'canceled'};

  const asset = result.assets[0];
  if (
    !asset.width ||
    !asset.height ||
    asset.width > 100000 ||
    asset.height > 100000
  ) {
    return {ok: false, reason: 'unsupported-format'};
  }
  const fileName =
    asset.fileName ?? asset.uri.split('/').pop()?.split('?')[0] ?? '';
  const mimeType = avatarContentType(fileName, asset.mimeType ?? null);
  if (!mimeType) return {ok: false, reason: 'unsupported-format'};
  if (asset.fileSize && !isSupportedAvatarSize(asset.fileSize)) {
    return {ok: false, reason: 'file-too-large'};
  }

  const blob = await (await fetch(asset.uri)).blob();
  if (!isSupportedAvatarSize(blob.size)) {
    return {
      ok: false,
      reason: blob.size === 0 ? 'empty-file' : 'file-too-large',
    };
  }
  if (validate) {
    try {
      const reason = await validate({blob, mimeType});
      if (reason) return {ok: false, reason};
      await Image.getSize(asset.uri);
    } catch {
      return {ok: false, reason: 'unsupported-format'};
    }
  }
  return {
    ok: true,
    image: {
      uri: asset.uri,
      fileName,
      mimeType,
      blob,
      width: asset.width,
      height: asset.height,
    },
  };
}
