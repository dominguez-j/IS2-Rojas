import type {MessageMention} from './ServerModel';

/**
 * Una mención es "propia" si es `@everyone`, si apunta al username del usuario
 * o si apunta a uno de los roles que tiene en ese servidor.
 */
export function isMentionForCurrentUser(
  mention: MessageMention,
  currentUsername: string | null | undefined,
  currentRoleNames: readonly string[] = [],
): boolean {
  if (mention.kind === 'everyone') return true;
  const target = mention.target.toLowerCase();
  if (mention.kind === 'user') {
    return target === currentUsername?.toLowerCase();
  }
  return currentRoleNames.some(role => role.toLowerCase() === target);
}

/** Texto corto para los badges: `1`, `2`, … `99+`. */
export function formatMentionCount(count: number): string {
  if (count > 99) return '99+';
  return String(Math.max(0, Math.trunc(count)));
}

/** Etiqueta accesible con singular o plural. */
export function mentionCountLabel(count: number): string {
  return `${formatMentionCount(count)} ${count === 1 ? 'mención' : 'menciones'}`;
}

/** Enriquece las menciones con `self` para que el texto y la fila las distingan. */
export function withSelfMentions(
  mentions: readonly MessageMention[] | undefined,
  currentUsername: string | null | undefined,
  currentRoleNames: readonly string[] = [],
): MessageMention[] {
  return (mentions ?? []).map(mention => ({
    ...mention,
    self: isMentionForCurrentUser(mention, currentUsername, currentRoleNames),
  }));
}
