/**
 * Estado de actividad que Messaging muestra de otros usuarios: combina la conexión con el estado
 * elegido en el perfil. Invisible y sin conexión se ven igual: `offline`.
 */
export type PresenceStatus = 'online' | 'idle' | 'do-not-disturb' | 'offline';

export const PRESENCE_STATUSES: readonly PresenceStatus[] = [
  'online',
  'idle',
  'do-not-disturb',
  'offline',
];

/** Máximo de usernames por frame `presence.query`. */
export const PRESENCE_QUERY_LIMIT = 100;

/** Valida el mapa de `presence.statuses`; descarta entradas desconocidas. */
export function parsePresenceStatuses(
  value: unknown,
): Record<string, PresenceStatus> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return {};
  const result: Record<string, PresenceStatus> = {};
  for (const [username, status] of Object.entries(value)) {
    if (PRESENCE_STATUSES.includes(status as PresenceStatus)) {
      result[username] = status as PresenceStatus;
    }
  }
  return result;
}
