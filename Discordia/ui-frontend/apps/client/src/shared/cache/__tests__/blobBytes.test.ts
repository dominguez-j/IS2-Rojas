import {blobBytes} from '../blobBytes';

it('usa arrayBuffer cuando Blob lo ofrece', async () => {
  const source = Uint8Array.from([1, 2, 255]);
  const blob = {arrayBuffer: async () => source.buffer} as Blob;
  await expect(blobBytes(blob)).resolves.toEqual(source);
});

it('lee el Blob nativo mediante FileReader cuando no existe arrayBuffer', async () => {
  const source = Uint8Array.from([1, 2, 255]);
  const reader = {
    result: source.buffer,
    onload: null as (() => void) | null,
    readAsArrayBuffer: jest.fn(function (this: {onload: (() => void) | null}) {
      this.onload?.();
    }),
  };
  const previous = Object.getOwnPropertyDescriptor(globalThis, 'FileReader');
  Object.defineProperty(globalThis, 'FileReader', {
    configurable: true,
    value: jest.fn(() => reader),
  });
  const blob = {size: 3} as Blob;
  try {
    await expect(blobBytes(blob)).resolves.toEqual(source);
    expect(reader.readAsArrayBuffer).toHaveBeenCalledWith(blob);
  } finally {
    if (previous) Object.defineProperty(globalThis, 'FileReader', previous);
    else Reflect.deleteProperty(globalThis, 'FileReader');
  }
});
