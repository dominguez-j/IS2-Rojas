const PALETTE = [
  '#8B5CF6',
  '#10B981',
  '#F59E0B',
  '#EC4899',
  '#0EA5E9',
  '#F43F5E',
  '#3B82F6',
  '#EF4444',
  '#06B6D4',
  '#14B8A6',
];

/** Iniciales para avatares de usuario: hasta dos palabras del nombre. */
export function initialsFor(value: string): string {
  return value
    .split(/[\s._-]+/)
    .filter(Boolean)
    .slice(0, 2)
    .map(part => part[0]?.toUpperCase() ?? '')
    .join('')
    .slice(0, 2);
}

/** Color estable derivado del username para avatares sin foto. */
export function colorForUsername(value: string): string {
  let hash = 0;
  for (const char of value) {
    hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  }
  return PALETTE[hash % PALETTE.length] ?? PALETTE[0]!;
}
