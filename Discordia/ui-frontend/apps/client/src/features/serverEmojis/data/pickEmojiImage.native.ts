import * as ImagePicker from 'expo-image-picker';
import {EMOJI_MAX_BYTES} from '@discordia/contracts';

import {emojiMimeType} from '../model/ServerEmojiModel';
import type {PickEmojiImageResult} from '../model/ServerEmojiModel';

export async function pickEmojiImage(): Promise<PickEmojiImageResult> {
  const permission = await ImagePicker.requestMediaLibraryPermissionsAsync();
  if (permission.status !== 'granted')
    return {ok: false, reason: 'permission-denied'};

  // Sin edición ni recompresión: el picker convertiría un GIF animado en una imagen fija.
  const result = await ImagePicker.launchImageLibraryAsync({
    mediaTypes: ['images'],
    allowsEditing: false,
    quality: 1,
  });
  const asset = result.canceled ? undefined : result.assets[0];
  if (!asset) return {ok: false, reason: 'canceled'};

  const fileName =
    asset.fileName ?? asset.uri.split('/').pop()?.split('?')[0] ?? 'emoji';
  const mimeType = emojiMimeType(fileName, asset.mimeType ?? null);
  if (!mimeType) return {ok: false, reason: 'unsupported-format'};

  if (asset.fileSize && asset.fileSize > EMOJI_MAX_BYTES) {
    return {ok: false, reason: 'file-too-large'};
  }
  // El selector no siempre informa el tamaño: se mide sobre los bytes, como en el avatar.
  const blob = await (await fetch(asset.uri)).blob();
  if (blob.size > EMOJI_MAX_BYTES) return {ok: false, reason: 'file-too-large'};

  return {
    ok: true,
    file: {uri: asset.uri, fileName, mimeType, sizeBytes: blob.size, blob},
  };
}
