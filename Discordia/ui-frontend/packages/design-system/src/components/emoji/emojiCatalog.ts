import emojiData from 'emoji-datasource/emoji.json';

export type EmojiEntry = {
  /** Glifo (puede ser secuencia ZWJ). Se dibuja con la fuente del SO. */
  char: string;
  /** Nombre en minúsculas para buscar (p. ej. "fire"). */
  name: string;
  /** Alias en minúsculas (p. ej. "thumbsup"). */
  aliases: readonly string[];
  /** Categoría original del dataset. */
  category: string;
};

const fromUnified = (unified: string) =>
  String.fromCodePoint(...unified.split('-').map(part => parseInt(part, 16)));

/**
 * Catálogo completo (emoji-datasource, datos JS puros: funciona en
 * web + native sin módulos nativos). Los glifos los dibuja la fuente de
 * emojis de cada SO; acá solo viajan los codepoints.
 */
export const EMOJI_CATALOG: readonly EmojiEntry[] = [...emojiData]
  // Los tonos de piel sueltos ("Component") no son emojis para elegir.
  .filter(entry => entry.category !== 'Component')
  // El archivo viene por codepoint: en el orden oficial "Emociones" arranca con 😀 😃 😄.
  .sort((a, b) => a.sort_order - b.sort_order)
  .map(entry => ({
    char: fromUnified(entry.unified),
    name: entry.short_name.toLowerCase(),
    aliases: entry.short_names.map(alias => alias.toLowerCase()),
    category: entry.category,
  }));

/** Máximo de resultados del buscador (el popover es acotado). */
export const EMOJI_SEARCH_LIMIT = 120;

const SPANISH_SEARCH_TERMS: Record<string, readonly string[]> = {
  alegria: ['joy', 'smile', 'grin'],
  aplauso: ['clap'],
  abrazo: ['hug', 'heart'],
  amor: ['heart', 'love'],
  bandera: ['flag'],
  beso: ['kiss'],
  cafe: ['coffee'],
  cara: ['face'],
  cansado: ['tired', 'sleep'],
  cerveza: ['beer'],
  cielo: ['sky'],
  corazon: ['heart'],
  comida: ['food', 'meal'],
  conejo: ['rabbit', 'bunny'],
  contento: ['smile', 'happy'],
  cumpleanos: ['birthday'],
  dormir: ['sleep', 'zzz'],
  enojo: ['angry', 'rage'],
  enojado: ['angry', 'rage'],
  estrella: ['star'],
  feliz: ['happy', 'smile', 'grin'],
  fiesta: ['party', 'celebration', 'tada'],
  frio: ['cold', 'snowflake'],
  fuego: ['fire'],
  gato: ['cat'],
  gato_negro: ['black_cat'],
  gracias: ['pray', 'heart'],
  helado: ['ice_cream'],
  lluvia: ['rain'],
  llorar: ['cry', 'sob'],
  mano: ['hand'],
  luna: ['moon'],
  musica: ['music'],
  ojos: ['eyes'],
  pajaro: ['bird'],
  perro: ['dog'],
  pescado: ['fish'],
  planta: ['plant', 'seedling'],
  pulgar_abajo: ['-1', 'thumbsdown'],
  pulgar_arriba: ['+1', 'thumbsup'],
  rayo: ['lightning', 'zap'],
  risa: ['laugh', 'joy', 'rofl'],
  sonrisa: ['smile', 'grin', 'smiley'],
  sol: ['sun'],
  triste: ['sad', 'cry'],
  unicornio: ['unicorn'],
};

const normalizeSearchText = (value: string) =>
  value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[\s-]+/g, '_');

/** Búsqueda por nombre o alias en inglés/español y por el propio glifo. */
export function searchEmojis(
  query: string,
  catalog: readonly EmojiEntry[] = EMOJI_CATALOG,
  limit: number = EMOJI_SEARCH_LIMIT,
): EmojiEntry[] {
  const rawQuery = query.trim();
  const q = normalizeSearchText(rawQuery);
  if (!q) return [];
  const translatedTerms = SPANISH_SEARCH_TERMS[q] ?? [];
  const matches: EmojiEntry[] = [];
  for (const entry of catalog) {
    const names = [entry.name, ...entry.aliases];
    const normalizedNames = names.map(normalizeSearchText);
    if (
      entry.char === rawQuery ||
      normalizedNames.some(name => name.includes(q)) ||
      translatedTerms.some(term =>
        normalizedNames.some(name => name.includes(normalizeSearchText(term))),
      )
    ) {
      matches.push(entry);
      if (matches.length >= limit) break;
    }
  }
  return matches;
}
