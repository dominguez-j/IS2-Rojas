import {UserProfileCache} from './UserProfileCache';
import type {SessionSnapshot, SessionStorage} from './CacheStore';

export const PROFILE_CACHE_LIMIT_BYTES = 50_000_000;
const PROFILE_CACHE_LIMIT_ACCOUNTS = 5;

export function profilesToEvict(
  sessions: SessionSnapshot[],
  avatarSizes: Record<string, number>,
  limit = PROFILE_CACHE_LIMIT_BYTES,
): string[] {
  let total = sessions.reduce(
    (bytes, session) =>
      bytes +
      JSON.stringify(session).length * 2 +
      (avatarSizes[session.username] ?? 0),
    0,
  );
  const evicted: string[] = [];
  for (const session of [...sessions].sort((a, b) => a.lastUsed - b.lastUsed)) {
    if (
      total <= limit &&
      sessions.length - evicted.length <= PROFILE_CACHE_LIMIT_ACCOUNTS
    )
      break;
    total -=
      JSON.stringify(session).length * 2 + (avatarSizes[session.username] ?? 0);
    evicted.push(session.username);
  }
  return evicted;
}

/**
 * Coordina metadatos e imágenes por cuenta y su presupuesto. Un username identifica
 * únicamente datos de UI: AuthProvider sigue validando la sesión y guardando
 * los tokens antes de que una pantalla pueda usar esta caché.
 */
export class ProfileCache {
  private readonly profiles = new Map<string, UserProfileCache>();
  private pending: Promise<unknown> = Promise.resolve();

  constructor(
    private readonly storage: SessionStorage,
    private readonly limitBytes = PROFILE_CACHE_LIMIT_BYTES,
  ) {}

  forUser(username: string): UserProfileCache {
    const key = username.toLowerCase();
    let profile = this.profiles.get(key);
    if (!profile) {
      profile = new UserProfileCache(key, this, this.storage);
      this.profiles.set(key, profile);
    }
    return profile;
  }

  touch(username: string): Promise<SessionSnapshot | null> {
    return this.serial(async () => {
      const snapshot = await this.storage.getSession(username);
      if (snapshot)
        await this.storage.putSession({
          ...snapshot,
          lastUsed: await this.nextUsageTime(),
        });
      return snapshot;
    });
  }

  async nextUsageTime(): Promise<number> {
    const sessions = await this.storage.listSessions();
    return Math.max(
      Date.now(),
      ...sessions.map(session => session.lastUsed + 1),
    );
  }

  write<T>(operation: () => Promise<T>): Promise<T> {
    return this.serial(async () => {
      const result = await operation();
      const sessions = await this.storage.listSessions();
      const sizes = await this.storage.listAvatarSizes();
      const knownAccounts = new Set(sessions.map(session => session.username));
      for (const username of Object.keys(sizes)) {
        if (!knownAccounts.has(username))
          await this.storage.deleteAvatar(username);
      }
      for (const username of profilesToEvict(
        sessions,
        sizes,
        this.limitBytes,
      )) {
        await this.storage.deleteAccount(username);
        this.profiles.delete(username);
      }
      return result;
    });
  }

  private serial<T>(operation: () => Promise<T>): Promise<T> {
    const result = this.pending.then(operation, operation);
    this.pending = result.catch(() => undefined);
    return result;
  }
}
