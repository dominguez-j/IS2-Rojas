import {avatarContentType, isSupportedAvatarSize} from './AvatarImagePicker';
import type {
  AvatarSelectionValidator,
  PickAvatarImageResult,
} from './AvatarImagePicker';

export function pickAvatarImage(
  validate?: AvatarSelectionValidator,
): Promise<PickAvatarImageResult> {
  return new Promise(resolve => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.png,.jpg,.jpeg,.webp,image/png,image/jpeg,image/webp';
    input.style.display = 'none';
    document.body.appendChild(input);
    const finish = (result: PickAvatarImageResult) => {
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
      async () => {
        const file = input.files?.[0];
        if (!file) return finish({ok: false, reason: 'canceled'});
        const mimeType = avatarContentType(file.name, file.type || null);
        if (!mimeType) return finish({ok: false, reason: 'unsupported-format'});
        if (!isSupportedAvatarSize(file.size)) {
          return finish({
            ok: false,
            reason: file.size === 0 ? 'empty-file' : 'file-too-large',
          });
        }
        try {
          const reason = await validate?.({blob: file, mimeType});
          if (reason) return finish({ok: false, reason});
        } catch {
          return finish({ok: false, reason: 'unsupported-format'});
        }
        const uri = URL.createObjectURL(file);
        const image = new Image();
        image.onload = () => {
          if (
            !image.naturalWidth ||
            !image.naturalHeight ||
            image.naturalWidth > 100000 ||
            image.naturalHeight > 100000
          ) {
            URL.revokeObjectURL(uri);
            finish({ok: false, reason: 'unsupported-format'});
            return;
          }
          finish({
            ok: true,
            image: {
              uri,
              fileName: file.name,
              mimeType,
              blob: file,
              width: image.naturalWidth,
              height: image.naturalHeight,
            },
          });
        };
        image.onerror = () => {
          URL.revokeObjectURL(uri);
          finish({ok: false, reason: 'unsupported-format'});
        };
        image.src = uri;
      },
      {once: true},
    );
    input.click();
  });
}
