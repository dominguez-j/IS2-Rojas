import {EMOJI_MAX_BYTES, EMOJI_MIME_TYPES} from '@discordia/contracts';

import {emojiMimeType} from '../model/ServerEmojiModel';
import type {PickEmojiImageResult} from '../model/ServerEmojiModel';

/** Input de archivo propio: el picker de Expo en web no expone el `File` para el multipart. */
export function pickEmojiImage(): Promise<PickEmojiImageResult> {
  return new Promise(resolve => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = ['.png', '.webp', '.gif', ...EMOJI_MIME_TYPES].join(',');
    input.style.display = 'none';
    document.body.appendChild(input);
    const finish = (result: PickEmojiImageResult) => {
      input.remove();
      resolve(result);
    };
    input.addEventListener(
      'cancel',
      () => finish({ok: false, reason: 'canceled'}),
      {once: true},
    );
    input.addEventListener(
      'change',
      () => {
        const file = input.files?.[0];
        if (!file) return finish({ok: false, reason: 'canceled'});
        const mimeType = emojiMimeType(file.name, file.type || null);
        if (!mimeType) return finish({ok: false, reason: 'unsupported-format'});
        if (file.size > EMOJI_MAX_BYTES)
          return finish({ok: false, reason: 'file-too-large'});
        finish({
          ok: true,
          file: {
            uri: URL.createObjectURL(file),
            fileName: file.name,
            mimeType,
            sizeBytes: file.size,
            blob: file,
          },
        });
      },
      {once: true},
    );
    input.click();
  });
}
