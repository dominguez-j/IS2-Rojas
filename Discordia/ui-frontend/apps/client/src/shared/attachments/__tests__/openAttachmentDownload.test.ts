import {Linking} from 'react-native';

import {openAttachmentDownload} from '../data/openAttachmentDownload.native';

const url = 'https://storage.googleapis.com/bucket/archivo?generation=15';

afterEach(() => jest.restoreAllMocks());

it('abre la URL autorizada en el sistema de Android o iOS', async () => {
  const opener = jest.spyOn(Linking, 'openURL').mockResolvedValue(undefined);
  await openAttachmentDownload(url);
  expect(opener).toHaveBeenCalledWith(url);
});

it('inicia la descarga web con el nombre firmado por FS en la misma pestaña', async () => {
  const {openAttachmentDownload: openWeb} = jest.requireActual<
    typeof import('../data/openAttachmentDownload')
  >('../data/openAttachmentDownload.ts');
  const link = {href: '', rel: '', click: jest.fn(), remove: jest.fn()};
  const fakeDocument = {
    createElement: jest.fn().mockReturnValue(link),
    body: {appendChild: jest.fn()},
  };
  const original = Object.getOwnPropertyDescriptor(globalThis, 'document');
  Object.defineProperty(globalThis, 'document', {
    configurable: true,
    value: fakeDocument,
  });
  try {
    await openWeb(url);
    expect(fakeDocument.createElement).toHaveBeenCalledWith('a');
    expect(fakeDocument.body.appendChild).toHaveBeenCalledWith(link);
    expect(link.href).toBe(url);
    expect(link.rel).toBe('noreferrer');
    expect(link.click).toHaveBeenCalledTimes(1);
    expect(link.remove).toHaveBeenCalledTimes(1);
  } finally {
    if (original) Object.defineProperty(globalThis, 'document', original);
    else Reflect.deleteProperty(globalThis, 'document');
  }
});
