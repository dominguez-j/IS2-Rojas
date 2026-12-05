import type {SessionSnapshot, SessionStorage, StoredAvatar} from './CacheStore';

type AvatarRow = {username: string; blob: Blob; uploadId?: string};
type LegacyRow = SessionSnapshot['profile'] & {
  username: string;
  lastUsed: number;
  avatar?: Blob;
};
const DATABASE = 'discordia-profile-cache';
const SESSIONS = 'sessions';
const AVATARS = 'avatars';
const urls = new Map<string, string>();

function result<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function release(username: string) {
  const url = urls.get(username);
  urls.delete(username);
  // React puede seguir mostrando la URI vieja durante el siguiente render.
  if (url) setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

async function openDatabase(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return null;
  const request = indexedDB.open(DATABASE, 2);
  request.onupgradeneeded = () => {
    const db = request.result;
    if (!db.objectStoreNames.contains(SESSIONS))
      db.createObjectStore(SESSIONS, {keyPath: 'username'});
    if (!db.objectStoreNames.contains(AVATARS))
      db.createObjectStore(AVATARS, {keyPath: 'username'});
    if (db.objectStoreNames.contains('profiles')) {
      const old = request.transaction!.objectStore('profiles');
      const sessions = request.transaction!.objectStore(SESSIONS);
      const avatars = request.transaction!.objectStore(AVATARS);
      const cursorRequest = old.openCursor();
      cursorRequest.onsuccess = () => {
        const cursor = cursorRequest.result;
        if (!cursor) {
          db.deleteObjectStore('profiles');
          return;
        }
        const row = cursor.value as LegacyRow;
        sessions.put({
          username: row.username,
          lastUsed: row.lastUsed,
          profile: {
            username: row.username,
            alias: row.alias,
            description: row.description ?? '',
            state: row.state,
            fallbackColor: row.fallbackColor,
          },
        } satisfies SessionSnapshot);
        if (row.avatar)
          avatars.put({
            username: row.username,
            blob: row.avatar,
          } satisfies AvatarRow);
        cursor.delete();
        cursor.continue();
      };
    }
  };
  return result(request);
}

async function read<T>(storeName: string, key: string): Promise<T | null> {
  const db = await openDatabase();
  if (!db) return null;
  try {
    return (
      ((await result(
        db.transaction(storeName).objectStore(storeName).get(key),
      )) as T | undefined) ?? null
    );
  } finally {
    db.close();
  }
}

async function all<T>(storeName: string): Promise<T[]> {
  const db = await openDatabase();
  if (!db) return [];
  try {
    return (await result(
      db.transaction(storeName).objectStore(storeName).getAll(),
    )) as T[];
  } finally {
    db.close();
  }
}

async function change(
  storeName: string,
  action: (store: IDBObjectStore) => IDBRequest,
): Promise<void> {
  const db = await openDatabase();
  if (!db) return;
  try {
    await result(
      action(db.transaction(storeName, 'readwrite').objectStore(storeName)),
    );
  } finally {
    db.close();
  }
}

/** Persistencia de UI por cuenta; no contiene tokens ni autentica al usuario. */
export class IndexedDbSessionStorage implements SessionStorage {
  getSession(username: string) {
    return read<SessionSnapshot>(SESSIONS, username);
  }
  listSessions() {
    return all<SessionSnapshot>(SESSIONS);
  }
  putSession(snapshot: SessionSnapshot) {
    return change(SESSIONS, store => store.put(snapshot));
  }
  deleteSession(username: string) {
    return change(SESSIONS, store => store.delete(username));
  }

  async deleteAccount(username: string): Promise<void> {
    const db = await openDatabase();
    if (!db) return;
    try {
      const transaction = db.transaction([SESSIONS, AVATARS], 'readwrite');
      transaction.objectStore(AVATARS).delete(username);
      transaction.objectStore(SESSIONS).delete(username);
      await new Promise<void>((resolve, reject) => {
        transaction.oncomplete = () => resolve();
        transaction.onabort = () => reject(transaction.error);
        transaction.onerror = () => reject(transaction.error);
      });
    } finally {
      db.close();
    }
    release(username);
  }

  async getAvatar(username: string): Promise<StoredAvatar | null> {
    const row = await read<AvatarRow>(AVATARS, username);
    if (!row) return null;
    let uri = urls.get(username);
    if (!uri) {
      uri = URL.createObjectURL(row.blob);
      urls.set(username, uri);
    }
    return {uri, bytes: row.blob.size, uploadId: row.uploadId};
  }

  async putAvatar(
    username: string,
    blob: Blob,
    uploadId?: string,
  ): Promise<StoredAvatar | null> {
    await change(AVATARS, store =>
      store.put({username, blob, uploadId} satisfies AvatarRow),
    );
    release(username);
    if (typeof indexedDB === 'undefined') return null;
    const uri = URL.createObjectURL(blob);
    urls.set(username, uri);
    return {uri, bytes: blob.size, uploadId};
  }

  async deleteAvatar(username: string): Promise<void> {
    await change(AVATARS, store => store.delete(username));
    release(username);
  }

  async listAvatarSizes(): Promise<Record<string, number>> {
    const rows = await all<AvatarRow>(AVATARS);
    return Object.fromEntries(rows.map(row => [row.username, row.blob.size]));
  }
}

export const platformSessionStorage = new IndexedDbSessionStorage();
