import {
  AVATAR_MAX_BYTES,
  isSupportedAvatarDimensions,
  isSupportedAvatarFormat,
  isSupportedAvatarSize,
} from '../AvatarImagePicker';

describe('AvatarImagePicker', () => {
  it('acepta PNG, JPEG y WEBP y rechaza formatos o metadatos incompatibles', () => {
    expect(isSupportedAvatarFormat('foto.jpg', 'image/jpeg')).toBe(true);
    expect(isSupportedAvatarFormat('foto.jpeg', null)).toBe(true);
    expect(isSupportedAvatarFormat('foto.png', 'image/png')).toBe(true);
    expect(isSupportedAvatarFormat('FOTO.JPG', null)).toBe(true);
    expect(isSupportedAvatarFormat('foto.gif', 'image/gif')).toBe(false);
    expect(isSupportedAvatarFormat('foto.webp', null)).toBe(true);
    expect(isSupportedAvatarFormat('foto.svg', 'image/svg+xml')).toBe(false);
    expect(isSupportedAvatarFormat('foto.bmp', 'image/bmp')).toBe(false);
    expect(isSupportedAvatarFormat('video.mp4', 'video/mp4')).toBe(false);
    expect(isSupportedAvatarFormat('foto.png', 'image/webp')).toBe(false);
  });

  it('acepta los límites inclusivos de lado y cantidad de píxeles', () => {
    expect(isSupportedAvatarDimensions(8_192, 1)).toBe(true);
    expect(isSupportedAvatarDimensions(5_000, 3_000)).toBe(true);
    expect(isSupportedAvatarDimensions(8_193, 1)).toBe(false);
    expect(isSupportedAvatarDimensions(1, 8_193)).toBe(false);
    expect(isSupportedAvatarDimensions(5_001, 3_000)).toBe(false);
    expect(isSupportedAvatarDimensions(0, 1)).toBe(false);
  });

  it('limita el tamaño a 5.000.000 bytes y rechaza archivos vacíos o sin tamaño', () => {
    expect(AVATAR_MAX_BYTES).toBe(5_000_000);
    expect(isSupportedAvatarSize(1024)).toBe(true);
    expect(isSupportedAvatarSize(AVATAR_MAX_BYTES)).toBe(true);
    expect(isSupportedAvatarSize(AVATAR_MAX_BYTES + 1)).toBe(false);
    expect(isSupportedAvatarSize(null)).toBe(false);
    expect(isSupportedAvatarSize(0)).toBe(false);
  });
});
