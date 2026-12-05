import type {
  PublicProfileSnapshot,
  PublicProfileStorage,
  StoredThumbnail,
} from './PublicProfileCacheStore';

type ThumbnailRow = {username: string; blob: Blob; uploadId: string};

/** Base y stores propios: no comparten cuota ni claves con el perfil propio. */
const DATABASE = 'discordia-public-profile-cache';
const PROFILES = 'profiles';
const THUMBNAILS = 'thumbnails';
const urls = new Map<string, {uri: string; uploadId: string}>();

function result<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function release(username: string) {
  const url = urls.get(username);
  urls.delete(username);
  // La vista puede seguir mostrando la URI anterior durante el próximo render.
  if (url) setTimeout(() => URL.revokeObjectURL(url.uri), 60_000);
}

async function openDatabase(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return null;
  const request = indexedDB.open(DATABASE, 1);
  request.onupgradeneeded = () => {
    const db = request.result;
    if (!db.objectStoreNames.contains(PROFILES)) {
      db.createObjectStore(PROFILES, {keyPath: 'username'});
    }
    if (!db.objectStoreNames.contains(THUMBNAILS)) {
      db.createObjectStore(THUMBNAILS, {keyPath: 'username'});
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
    const transaction = db.transaction(storeName, 'readwrite');
    const committed = new Promise<void>((resolve, reject) => {
      transaction.oncomplete = () => resolve();
      transaction.onerror = () =>
        reject(transaction.error ?? new Error('No se pudo guardar la caché.'));
      transaction.onabort = () =>
        reject(transaction.error ?? new Error('Escritura de caché cancelada.'));
    });
    action(transaction.objectStore(storeName));
    await committed;
  } finally {
    db.close();
  }
}

/** Metadatos y miniaturas públicas; no contiene URLs firmadas ni tokens. */
export class IndexedDbPublicProfileStorage implements PublicProfileStorage {
  getProfile(username: string) {
    return read<PublicProfileSnapshot>(PROFILES, username);
  }

  listProfiles() {
    return all<PublicProfileSnapshot>(PROFILES);
  }

  putProfile(snapshot: PublicProfileSnapshot) {
    return change(PROFILES, store => store.put(snapshot));
  }

  async deleteProfile(username: string): Promise<void> {
    await change(PROFILES, store => store.delete(username));
  }

  async getThumbnail(username: string): Promise<StoredThumbnail | null> {
    const row = await read<ThumbnailRow>(THUMBNAILS, username);
    if (!row) return null;
    let current = urls.get(username);
    if (current?.uploadId !== row.uploadId) {
      release(username);
      current = {uri: URL.createObjectURL(row.blob), uploadId: row.uploadId};
      urls.set(username, current);
    }
    return {uri: current!.uri, bytes: row.blob.size, uploadId: row.uploadId};
  }

  async putThumbnail(
    username: string,
    blob: Blob,
    uploadId: string,
  ): Promise<StoredThumbnail | null> {
    await change(THUMBNAILS, store =>
      store.put({username, blob, uploadId} satisfies ThumbnailRow),
    );
    release(username);
    if (typeof indexedDB === 'undefined') return null;
    const uri = URL.createObjectURL(blob);
    urls.set(username, {uri, uploadId});
    return {uri, bytes: blob.size, uploadId};
  }

  async deleteThumbnail(username: string): Promise<void> {
    await change(THUMBNAILS, store => store.delete(username));
    release(username);
  }

  async listThumbnailSizes(): Promise<Record<string, number>> {
    const rows = await all<ThumbnailRow>(THUMBNAILS);
    return Object.fromEntries(rows.map(row => [row.username, row.blob.size]));
  }
}

export const platformPublicProfileStorage = new IndexedDbPublicProfileStorage();
