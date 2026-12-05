import {
  decodeEmojiTokens,
  describeEmojiRejection,
  emojiMimeType,
  encodeEmojiShortcodes,
  emojiToken,
  splitMessageEmojis,
  toEmojiOptions,
  validateEmojiUpload,
} from '../model/ServerEmojiModel';
import type {
  EmojiUploadFile,
  ServerEmoji,
  ServerEmojiCatalog,
} from '../model/ServerEmojiModel';

const PARTY: ServerEmoji = {
  id: '0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b',
  name: 'party',
  imageUrl: 'https://cdn/party.png',
  available: true,
  status: 'AVAILABLE',
  rejectionReason: null,
};
const OLD: ServerEmoji = {
  id: '0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c',
  name: 'old',
  imageUrl: 'https://cdn/old.png',
  available: false,
  status: 'AVAILABLE',
  rejectionReason: null,
};

const FILE: EmojiUploadFile = {
  uri: 'blob:emoji',
  fileName: 'party.png',
  mimeType: 'image/png',
  sizeBytes: 1024,
  blob: new Blob(['x'], {type: 'image/png'}),
};

function catalog(
  overrides: Partial<ServerEmojiCatalog> = {},
): ServerEmojiCatalog {
  return {
    emojis: [PARTY, OLD],
    used: 1,
    capacity: 50,
    canManage: true,
    ...overrides,
  };
}

describe('ServerEmojiModel', () => {
  it('arma el token con nombre e id y lo vuelve a partir en el texto', () => {
    const text = `hola ${emojiToken(PARTY)} chau`;

    expect(splitMessageEmojis(text, [PARTY])).toEqual([
      {kind: 'text', text: 'hola '},
      {kind: 'emoji', name: 'party', emoji: PARTY},
      {kind: 'text', text: ' chau'},
    ]);
  });

  it('resuelve los emojis eliminados para no alterar los mensajes viejos', () => {
    expect(splitMessageEmojis(emojiToken(OLD), [PARTY, OLD])).toEqual([
      {kind: 'emoji', name: 'old', emoji: OLD},
    ]);
  });

  it('deja el token sin resolver cuando el id no está en el catálogo', () => {
    expect(splitMessageEmojis(emojiToken(PARTY), [])).toEqual([
      {kind: 'emoji', name: 'party', emoji: null},
    ]);
  });

  it('no toca el texto sin tokens', () => {
    expect(splitMessageEmojis('sin emojis :party:', [PARTY])).toEqual([
      {kind: 'text', text: 'sin emojis :party:'},
    ]);
  });

  it('solo ofrece en el selector los emojis vigentes, con `:nombre:` como valor', () => {
    expect(toEmojiOptions([PARTY, OLD])).toEqual([
      {id: PARTY.id, name: 'party', imageUrl: PARTY.imageUrl, value: ':party:'},
    ]);
  });

  it('al enviar pasa `:nombre:` de un emoji vigente a su token y deja el resto como texto', () => {
    expect(
      encodeEmojiShortcodes('hola :party: y :PARTY: :old: :nada:', [
        PARTY,
        OLD,
      ]),
    ).toBe(`hola ${emojiToken(PARTY)} y ${emojiToken(PARTY)} :old: :nada:`);
  });

  it('no toca los tokens que ya estaban en el texto', () => {
    const text = `${emojiToken(OLD)} :party:`;
    expect(encodeEmojiShortcodes(text, [PARTY, OLD])).toBe(
      `${emojiToken(OLD)} ${emojiToken(PARTY)}`,
    );
  });

  it('para editar abrevia solo los tokens que vuelven al mismo emoji', () => {
    const replaced = {...PARTY, id: '0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5d'};
    const text = `${emojiToken(PARTY)} ${emojiToken(OLD)} ${emojiToken(replaced)}`;
    expect(decodeEmojiTokens(text, [PARTY, OLD])).toBe(
      `:party: ${emojiToken(OLD)} ${emojiToken(replaced)}`,
    );
    expect(
      encodeEmojiShortcodes(decodeEmojiTokens(text, [PARTY, OLD]), [
        PARTY,
        OLD,
      ]),
    ).toBe(text);
  });

  it('acepta PNG, WebP y GIF por mime o por extensión', () => {
    expect(emojiMimeType('a.png', 'image/png')).toBe('image/png');
    expect(emojiMimeType('a.gif', null)).toBe('image/gif');
    expect(emojiMimeType('a.webp', null)).toBe('image/webp');
    expect(emojiMimeType('a.jpg', 'image/jpeg')).toBeNull();
    expect(emojiMimeType('a.jpg', null)).toBeNull();
  });

  describe('validateEmojiUpload', () => {
    it('acepta un nombre y archivo válidos con lugar libre', () => {
      expect(validateEmojiUpload('party_2', FILE, catalog())).toBeNull();
    });

    it('exige elegir una imagen', () => {
      expect(validateEmojiUpload('party_2', null, catalog())).toMatch(
        /Elegí una imagen/,
      );
    });

    it('rechaza nombres con espacios o fuera de largo', () => {
      expect(validateEmojiUpload('con espacio', FILE, catalog())).toMatch(
        /Nombre inválido/,
      );
      expect(validateEmojiUpload('a', FILE, catalog())).toMatch(
        /Nombre inválido/,
      );
    });

    it('rechaza archivos de más de 5 MB', () => {
      expect(
        validateEmojiUpload(
          'party_2',
          {...FILE, sizeBytes: 5 * 1024 * 1024 + 1},
          catalog(),
        ),
      ).toMatch(/5 MB/);
    });

    it('rechaza un nombre vigente repetido pero permite reusar el de uno eliminado', () => {
      expect(validateEmojiUpload('PARTY', FILE, catalog())).toMatch(
        /Ya hay un emoji/,
      );
      expect(validateEmojiUpload('old', FILE, catalog())).toBeNull();
    });

    it('rechaza cuando no quedan lugares', () => {
      expect(validateEmojiUpload('nuevo', FILE, catalog({used: 50}))).toMatch(
        /lugares libres/,
      );
    });
  });

  it('no ofrece ni resuelve emojis sin imagen validada', () => {
    const pending: ServerEmoji = {
      ...PARTY,
      status: 'PENDING',
      imageUrl: null,
      available: false,
    };

    expect(toEmojiOptions([pending])).toEqual([]);
    expect(splitMessageEmojis(emojiToken(pending), [pending])).toEqual([
      {kind: 'emoji', name: 'party', emoji: null},
    ]);
  });

  it('cuenta como ocupado el nombre de un emoji todavía pendiente', () => {
    const pending: ServerEmoji = {
      ...PARTY,
      status: 'PENDING',
      imageUrl: null,
      available: false,
    };

    expect(
      validateEmojiUpload('party', FILE, catalog({emojis: [pending]})),
    ).toMatch(/Ya hay un emoji/);
  });

  it('traduce los motivos de rechazo sin mostrar el código', () => {
    expect(describeEmojiRejection('SIZE_OUT_OF_RANGE')).toBe(
      'la imagen pesa más de 5 MB',
    );
    expect(describeEmojiRejection('ALGO_NUEVO')).toBe(
      'la imagen no pasó la validación',
    );
    expect(describeEmojiRejection(null)).toBe(
      'la imagen no pasó la validación',
    );
  });
});
