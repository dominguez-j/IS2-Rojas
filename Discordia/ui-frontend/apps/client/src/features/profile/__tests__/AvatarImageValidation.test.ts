import {crc32, deflateSync} from 'node:zlib';

import {inspectAvatarBytes} from '../model/AvatarImageValidation';

function pngChunk(type: string, bytes: Buffer): Buffer {
  const chunk = Buffer.alloc(bytes.length + 12);
  chunk.writeUInt32BE(bytes.length, 0);
  chunk.write(type, 4, 'ascii');
  bytes.copy(chunk, 8);
  chunk.writeUInt32BE(crc32(chunk.subarray(4, -4)), chunk.length - 4);
  return chunk;
}

function png(width = 1, height = 1): Buffer {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  return Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'),
    pngChunk('IHDR', header),
    pngChunk('IDAT', deflateSync(Buffer.from([0, 255]))),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}
const jpeg = 'ffd8ffc0000b080001000101011100ffda0008010100003f0000ffd9';
const webp = 'UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA';

describe('inspección del avatar antes de cargar', () => {
  it.each([
    ['image/png', png()],
    ['image/jpeg', Buffer.from(jpeg, 'hex')],
    ['image/webp', Buffer.from(webp, 'base64')],
  ] as const)('verifica la estructura de %s', (mimeType, image) => {
    expect(inspectAvatarBytes(image, mimeType)).toBeNull();
    expect(inspectAvatarBytes(image.subarray(0, -1), mimeType)).toBe(
      'unsupported-format',
    );
    expect(
      inspectAvatarBytes(Buffer.concat([image, Buffer.alloc(1)]), mimeType),
    ).toBe('unsupported-format');
  });

  it('rechaza un archivo con firma de otro MIME y el CRC inválido de un PNG', () => {
    const bytes = png();
    expect(inspectAvatarBytes(bytes, 'image/jpeg')).toBe('unsupported-format');
    bytes.writeUInt8(bytes.readUInt8(29) ^ 1, 29);
    expect(inspectAvatarBytes(bytes, 'image/png')).toBe('unsupported-format');
  });

  it.each([
    [8192, 1, null],
    [1, 8192, null],
    [5000, 3000, null],
    [8193, 1, 'dimensions-too-large'],
    [1, 8193, 'dimensions-too-large'],
    [5001, 3000, 'dimensions-too-large'],
  ] as const)(
    'aplica límites a las dimensiones codificadas %d × %d',
    (width, height, reason) => {
      const bytes = Buffer.from(jpeg, 'hex');
      bytes.writeUInt16BE(height, 7);
      bytes.writeUInt16BE(width, 9);
      expect(inspectAvatarBytes(bytes, 'image/jpeg')).toBe(reason);
      expect(inspectAvatarBytes(png(width, height), 'image/png')).toBe(reason);
      const webpBytes = Buffer.from(webp, 'base64');
      webpBytes.writeUInt16LE(width, 26);
      webpBytes.writeUInt16LE(height, 28);
      expect(inspectAvatarBytes(webpBytes, 'image/webp')).toBe(reason);
    },
  );

  it('acepta un PNG bien formado de exactamente 5.000.000 bytes', () => {
    const original = png();
    const comment = Buffer.alloc(5_000_000 - original.length - 12, 0x61);
    comment.write('Nota\0');
    const bytes = Buffer.concat([
      original.subarray(0, -12),
      pngChunk('tEXt', comment),
      original.subarray(-12),
    ]);
    expect(bytes.length).toBe(5_000_000);
    expect(inspectAvatarBytes(bytes, 'image/png')).toBeNull();
  });

  it('usa las dimensiones codificadas del JPEG aunque EXIF rote su presentación', () => {
    const bytes = Buffer.from(jpeg, 'hex');
    bytes.writeUInt16BE(8120, 9);
    const orientation = Buffer.from(
      'ffe100224578696600004d4d002a00000008000101120003000000010006000000000000',
      'hex',
    );
    const rotated = Buffer.concat([
      bytes.subarray(0, 2),
      orientation,
      bytes.subarray(2),
    ]);
    expect(inspectAvatarBytes(rotated, 'image/jpeg')).toBeNull();
  });

  it('permite varios scans JPEG con datos escapados y marcadores de reinicio', () => {
    const bytes = Buffer.from(
      'ffd8ffc2000b080002000101011100ffda000801010000000000ff00ffd000ffda0008010100013f0000ffd9',
      'hex',
    );
    expect(inspectAvatarBytes(bytes, 'image/jpeg')).toBeNull();
  });

  it('permite un WebP animado y comprueba los límites internos de cada frame', () => {
    const frame = Buffer.from(webp, 'base64').subarray(12);
    const header = Buffer.from(
      '524946460000000057454250565038580a00000002000000000000000000414e494d06000000000000000000414e4d4600000000',
      'hex',
    );
    header.writeUInt32LE(16 + frame.length, header.length - 4);
    const animation = Buffer.concat([header, Buffer.alloc(16), frame]);
    animation.writeUInt32LE(animation.length - 8, 4);
    expect(inspectAvatarBytes(animation, 'image/webp')).toBeNull();
    animation.writeUInt32LE(0xffff, header.length + 20);
    expect(inspectAvatarBytes(animation, 'image/webp')).toBe(
      'unsupported-format',
    );
  });
});
