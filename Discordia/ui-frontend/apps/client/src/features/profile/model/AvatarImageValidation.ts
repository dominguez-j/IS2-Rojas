import {
  isSupportedAvatarDimensions,
  type AvatarInspectionFailure,
  type PickedAvatarImage,
} from '@discordia/design-system';

type Dimensions = {width: number; height: number};

export function inspectAvatarBytes(
  bytes: Uint8Array,
  mimeType: PickedAvatarImage['mimeType'],
): AvatarInspectionFailure | null {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let dimensions: Dimensions | null;
  switch (mimeType) {
    case 'image/png':
      dimensions = readPng(view);
      break;
    case 'image/jpeg':
      dimensions = readJpeg(view);
      break;
    case 'image/webp':
      dimensions = readWebp(view);
      break;
  }

  if (!dimensions || dimensions.width === 0 || dimensions.height === 0)
    return 'unsupported-format';
  return isSupportedAvatarDimensions(dimensions.width, dimensions.height)
    ? null
    : 'dimensions-too-large';
}

function tag(view: DataView, offset: number): string {
  return String.fromCharCode(
    view.getUint8(offset),
    view.getUint8(offset + 1),
    view.getUint8(offset + 2),
    view.getUint8(offset + 3),
  );
}

const crcTable = Uint32Array.from({length: 256}, (_, index) => {
  let crc = index;
  for (let bit = 0; bit < 8; bit++)
    crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0);
  return crc;
});

function pngCrc(view: DataView, start: number, end: number): number {
  let crc = 0xffffffff;
  for (let offset = start; offset < end; offset++)
    crc = (crc >>> 8) ^ crcTable[(crc ^ view.getUint8(offset)) & 0xff]!;
  return (crc ^ 0xffffffff) >>> 0;
}

const pngDepths: Readonly<Record<number, readonly number[]>> = {
  0: [1, 2, 4, 8, 16],
  2: [8, 16],
  3: [1, 2, 4, 8],
  4: [8, 16],
  6: [8, 16],
};

function readPng(view: DataView): Dimensions | null {
  const size = view.byteLength;
  if (
    size < 33 ||
    view.getUint32(0) !== 0x89504e47 ||
    view.getUint32(4) !== 0x0d0a1a0a ||
    view.getUint32(8) !== 13 ||
    tag(view, 12) !== 'IHDR' ||
    !pngDepths[view.getUint8(25)]?.includes(view.getUint8(24)) ||
    view.getUint8(26) !== 0 ||
    view.getUint8(27) !== 0 ||
    view.getUint8(28) > 1
  )
    return null;

  let hasData = false;
  let dataEnded = false;
  for (let offset = 8; offset <= size - 12;) {
    const length = view.getUint32(offset);
    if (length > size - offset - 12) return null;
    const type = tag(view, offset + 4);
    const crcOffset = offset + 8 + length;
    if (
      !/^[A-Za-z]{4}$/.test(type) ||
      (offset !== 8 && type === 'IHDR') ||
      pngCrc(view, offset + 4, crcOffset) !== view.getUint32(crcOffset)
    )
      return null;

    if (type === 'IDAT') {
      if (dataEnded) return null;
      hasData = true;
    } else if (hasData) {
      dataEnded = true;
    }
    offset = crcOffset + 4;
    if (type === 'IEND')
      return hasData && length === 0 && offset === size
        ? {width: view.getUint32(16), height: view.getUint32(20)}
        : null;
  }
  return null;
}

function isJpegFrame(marker: number): boolean {
  return (
    marker >= 0xc0 &&
    marker <= 0xcf &&
    marker !== 0xc4 &&
    marker !== 0xc8 &&
    marker !== 0xcc
  );
}

function isJpegRestart(marker: number): boolean {
  return marker >= 0xd0 && marker <= 0xd7;
}

function skipJpegScan(view: DataView, start: number): number {
  let offset = start;
  while (offset < view.byteLength) {
    if (view.getUint8(offset) !== 0xff) {
      offset++;
      continue;
    }
    if (offset + 1 === view.byteLength) break;
    const next = view.getUint8(offset + 1);
    if (next !== 0 && !isJpegRestart(next)) break;
    offset += 2;
  }
  return offset;
}

function readJpeg(view: DataView): Dimensions | null {
  const size = view.byteLength;
  if (size < 2 || view.getUint16(0) !== 0xffd8) return null;

  let offset = 2;
  let dimensions: Dimensions | null = null;
  let hasScan = false;
  while (offset < size) {
    if (view.getUint8(offset++) !== 0xff) return null;
    while (offset < size && view.getUint8(offset) === 0xff) offset++;
    if (offset === size) return null;
    const marker = view.getUint8(offset++);
    if (marker === 0xd9) return hasScan && offset === size ? dimensions : null;
    if (marker === 0 || marker === 0xd8 || isJpegRestart(marker)) return null;
    if (marker === 1) continue;
    if (offset > size - 2) return null;
    const length = view.getUint16(offset);
    if (length < 2 || length > size - offset) return null;

    if (isJpegFrame(marker)) {
      if (length < 8) return null;
      const components = view.getUint8(offset + 7);
      if (components === 0 || length !== 8 + 3 * components) return null;
      dimensions ??= {
        width: view.getUint16(offset + 5),
        height: view.getUint16(offset + 3),
      };
    } else if (marker === 0xda) {
      if (!dimensions || length < 6) return null;
      const components = view.getUint8(offset + 2);
      if (components === 0 || length !== 6 + 2 * components) return null;
      hasScan = true;
      const scanStart = offset + length;
      offset = skipJpegScan(view, scanStart);
      if (offset === scanStart) return null;
      continue;
    }
    offset += length;
  }
  return null;
}

function uint24LE(view: DataView, offset: number): number {
  return view.getUint16(offset, true) + (view.getUint8(offset + 2) << 16);
}

function readWebpFrame(
  view: DataView,
  type: string,
  start: number,
  length: number,
): Dimensions | null {
  if (type === 'VP8L') {
    if (length < 5 || view.getUint8(start) !== 0x2f) return null;
    const bits = view.getUint32(start + 1, true);
    if (bits >>> 29) return null;
    return {width: (bits & 0x3fff) + 1, height: ((bits >>> 14) & 0x3fff) + 1};
  }

  if (
    length < 10 ||
    (view.getUint8(start) & 1) !== 0 ||
    view.getUint8(start + 3) !== 0x9d ||
    view.getUint16(start + 4) !== 0x012a
  )
    return null;
  return {
    width: view.getUint16(start + 6, true) & 0x3fff,
    height: view.getUint16(start + 8, true) & 0x3fff,
  };
}

function readWebpChunks(
  view: DataView,
  start: number,
  end: number,
  frame = false,
): Dimensions | null {
  let offset = start;
  let canvas: Dimensions | null = null;
  let still: Dimensions | null = null;
  let animated = false;
  let hasAnimationHeader = false;
  let hasFrames = false;
  while (offset <= end - 8) {
    const type = tag(view, offset);
    const length = view.getUint32(offset + 4, true);
    const content = offset + 8;
    const pad = length % 2;
    if (length + pad > end - content) return null;
    if (pad && view.getUint8(content + length) !== 0) return null;

    switch (type) {
      case 'VP8 ':
      case 'VP8L':
        if (still || animated) return null;
        still = readWebpFrame(view, type, content, length);
        if (!still || !still.width || !still.height) return null;
        break;
      case 'VP8X':
        if (frame || offset !== start || length !== 10) return null;
        animated = (view.getUint8(content) & 2) !== 0;
        canvas = {
          width: uint24LE(view, content + 4) + 1,
          height: uint24LE(view, content + 7) + 1,
        };
        break;
      case 'ANIM':
        if (animated) {
          if (hasAnimationHeader || length !== 6) return null;
          hasAnimationHeader = true;
        }
        break;
      case 'ANMF': {
        if (!canvas || !hasAnimationHeader || length < 16) return null;
        const pixels = readWebpChunks(
          view,
          content + 16,
          content + length,
          true,
        );
        if (!pixels) return null;
        const width = uint24LE(view, content + 6) + 1;
        const height = uint24LE(view, content + 9) + 1;
        const x = uint24LE(view, content) * 2;
        const y = uint24LE(view, content + 3) * 2;
        if (
          pixels.width !== width ||
          pixels.height !== height ||
          x + width > canvas.width ||
          y + height > canvas.height
        )
          return null;
        hasFrames = true;
        break;
      }
    }
    offset = content + length + pad;
  }
  if (offset !== end || (!still && !hasFrames)) return null;
  if (
    still &&
    canvas &&
    (still.width !== canvas.width || still.height !== canvas.height)
  )
    return null;
  return canvas ?? still;
}

function readWebp(view: DataView): Dimensions | null {
  const size = view.byteLength;
  if (
    size < 12 ||
    tag(view, 0) !== 'RIFF' ||
    tag(view, 8) !== 'WEBP' ||
    view.getUint32(4, true) + 8 !== size
  )
    return null;
  return readWebpChunks(view, 12, size);
}
