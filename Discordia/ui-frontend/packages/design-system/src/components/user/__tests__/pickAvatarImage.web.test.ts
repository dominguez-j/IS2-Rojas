import {pickAvatarImage} from '../pickAvatarImage.web';

describe('selector web de avatar', () => {
  const originalDocument = global.document;
  const originalImage = global.Image;
  const originalCreateObjectURL = URL.createObjectURL;

  afterEach(() => {
    Object.defineProperty(global, 'document', {
      configurable: true,
      value: originalDocument,
    });
    Object.defineProperty(global, 'Image', {
      configurable: true,
      value: originalImage,
    });
    Object.defineProperty(URL, 'createObjectURL', {
      configurable: true,
      value: originalCreateObjectURL,
    });
  });

  it.each([false, true])(
    'aplica la validación previa antes de abrir una imagen (rechazo: %s)',
    async invalid => {
      let accept = '';
      const file = {name: 'avatar.webp', type: 'image/webp', size: 123};
      const listeners: Record<string, () => void> = {};
      const input = {
        type: '',
        style: {display: ''},
        set accept(value: string) {
          accept = value;
        },
        get accept() {
          return accept;
        },
        files: [file],
        addEventListener: (event: string, listener: () => void) => {
          listeners[event] = listener;
        },
        remove: jest.fn(),
        click: () => listeners.change?.(),
      };
      Object.defineProperty(global, 'document', {
        configurable: true,
        value: {createElement: () => input, body: {appendChild: jest.fn()}},
      });
      Object.defineProperty(URL, 'createObjectURL', {
        configurable: true,
        value: jest.fn(() => 'blob:avatar'),
      });
      class MockImage {
        naturalWidth = 800;
        naturalHeight = 600;
        onload?: () => void;
        set src(_value: string) {
          this.onload?.();
        }
      }
      Object.defineProperty(global, 'Image', {
        configurable: true,
        value: MockImage,
      });

      const validate = jest.fn(async () =>
        invalid ? ('unsupported-format' as const) : null,
      );
      const result = await pickAvatarImage(validate);

      expect(validate).toHaveBeenCalledWith({
        blob: file,
        mimeType: 'image/webp',
      });
      expect(input.remove).toHaveBeenCalled();
      if (invalid) {
        expect(URL.createObjectURL).not.toHaveBeenCalled();
        expect(result).toEqual({ok: false, reason: 'unsupported-format'});
        return;
      }
      expect(input.type).toBe('file');
      expect(accept).toContain('.webp');
      expect(accept).not.toContain('.svg');
      expect(result).toEqual({
        ok: true,
        image: {
          uri: 'blob:avatar',
          fileName: 'avatar.webp',
          mimeType: 'image/webp',
          blob: file,
          width: 800,
          height: 600,
        },
      });
      expect(input.remove).toHaveBeenCalled();
    },
  );
});
