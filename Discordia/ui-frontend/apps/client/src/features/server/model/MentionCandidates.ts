import type {ServerMember} from './ServerModel';

/** Opción del autocompletado de menciones. */
export type MentionCandidate = {
  kind: 'user' | 'role' | 'everyone';
  /** Texto que se inserta después de `@`. */
  value: string;
  /** Texto visible en la lista. */
  label: string;
};

const MAX_SUGGESTIONS = 8;
const MAX_QUERY_LENGTH = 30;
const WORD_CHARACTER = /[a-z0-9._-]/i;

/**
 * Arma las opciones con los miembros del servidor, sus roles y `@everyone`.
 * Los usuarios van por username canónico (lo que entiende el backend) y se
 * muestran con su alias para que la lista sea legible.
 */
export function buildMentionCandidates(
  members: readonly ServerMember[],
  roleNames: readonly string[],
  canMentionEveryone: boolean,
): MentionCandidate[] {
  const seen = new Set<string>();
  const users: MentionCandidate[] = [];
  for (const member of members) {
    const username = member.username?.trim().toLowerCase();
    if (!username || seen.has(username)) continue;
    seen.add(username);
    users.push({
      kind: 'user',
      value: username,
      label: member.name?.trim() || username,
    });
  }
  users.sort((a, b) => a.label.localeCompare(b.label));

  const roles = [...new Set(roleNames.map(name => name.trim()))]
    .filter(name => name.length > 0 && name.toLowerCase() !== '@everyone')
    .sort((a, b) => a.localeCompare(b))
    .map(name => ({kind: 'role' as const, value: name, label: name}));

  return [
    ...(canMentionEveryone
      ? [{kind: 'everyone' as const, value: 'everyone', label: '@everyone'}]
      : []),
    ...users,
    ...roles,
  ];
}

/**
 * Detecta el token de mención que se está escribiendo antes del cursor. Devuelve
 * `null` si no hay `@`, si forma parte de otra palabra (un email) o si el token
 * ya terminó con un espacio.
 */
export function findMentionQuery(
  value: string,
  cursor: number,
): {start: number; query: string} | null {
  if (cursor < 0 || cursor > value.length) return null;
  const beforeCursor = value.slice(0, cursor);
  const at = beforeCursor.lastIndexOf('@');
  if (at === -1) return null;
  if (at > 0 && WORD_CHARACTER.test(value[at - 1] ?? '')) return null;

  const query = value.slice(at + 1, cursor);
  if (query.includes('\n') || query.includes('@')) return null;
  if (/\s$/.test(query)) return null;
  if (query.length > MAX_QUERY_LENGTH) return null;
  return {start: at, query};
}

export function filterMentionCandidates(
  candidates: readonly MentionCandidate[],
  query: string,
): MentionCandidate[] {
  const normalized = query.trim().toLowerCase();
  if (!normalized) {
    return candidates.slice(0, MAX_SUGGESTIONS);
  }
  return candidates
    .filter(
      candidate =>
        candidate.value.toLowerCase().startsWith(normalized) ||
        candidate.label.toLowerCase().startsWith(normalized),
    )
    .slice(0, MAX_SUGGESTIONS);
}

export function insertMention(
  value: string,
  start: number,
  cursor: number,
  candidate: MentionCandidate,
): {text: string; cursor: number} {
  const inserted = `@${candidate.value} `;
  return {
    text: `${value.slice(0, start)}${inserted}${value.slice(cursor)}`,
    cursor: start + inserted.length,
  };
}

export function mentionKindLabel(kind: MentionCandidate['kind']): string {
  switch (kind) {
    case 'everyone':
      return 'Todos';
    case 'role':
      return 'Rol';
    case 'user':
      return 'Miembro';
  }
}
