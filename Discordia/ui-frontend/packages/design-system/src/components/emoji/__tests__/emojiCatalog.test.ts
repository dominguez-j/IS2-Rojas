import {EMOJI_CATALOG, searchEmojis} from '../emojiCatalog';

describe('emojiCatalog', () => {
  it('expone el catálogo completo con glifos derivados del unified', () => {
    expect(EMOJI_CATALOG.length).toBeGreaterThan(1500);
    const grinning = EMOJI_CATALOG.find(entry => entry.name === 'grinning');
    expect(grinning?.char).toBe('😀');
  });

  it('busca por nombre o alias con límite', () => {
    expect(searchEmojis('')).toEqual([]);
    const fire = searchEmojis('fire');
    expect(fire.some(entry => entry.char === '🔥')).toBe(true);
    expect(searchEmojis('zzz_no_existe', EMOJI_CATALOG)).toEqual([]);
    expect(searchEmojis('a', EMOJI_CATALOG, 5)).toHaveLength(5);
  });

  it('busca términos comunes en español con o sin acentos', () => {
    expect(searchEmojis('fuego').some(entry => entry.char === '🔥')).toBe(true);
    expect(searchEmojis('sonrisa').some(entry => entry.char === '😀')).toBe(
      true,
    );
    expect(
      searchEmojis('corazón').some(entry => entry.name.includes('heart')),
    ).toBe(true);
  });

  it('sigue el orden oficial: Emociones arranca con las caritas', () => {
    const smileys = EMOJI_CATALOG.filter(
      entry => entry.category === 'Smileys & Emotion',
    );
    expect(smileys.slice(0, 3).map(entry => entry.char)).toEqual([
      '😀',
      '😃',
      '😄',
    ]);
  });

  it('no incluye los tonos de piel sueltos', () => {
    expect(EMOJI_CATALOG.some(entry => entry.category === 'Component')).toBe(
      false,
    );
  });
});
