import type {SnapshotStorage} from './SnapshotStorage';

export function createSnapshotStorage(database: string): SnapshotStorage {
  const open = () =>
    new Promise<IDBDatabase | null>((resolve, reject) => {
      if (typeof indexedDB === 'undefined') {
        resolve(null);
        return;
      }
      const request = indexedDB.open(database, 1);
      request.onupgradeneeded = () =>
        request.result.createObjectStore('snapshots');
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error);
    });
  const change = async (key: string, value?: unknown) => {
    const db = await open();
    if (!db) return;
    try {
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction('snapshots', 'readwrite');
        tx.oncomplete = () => resolve();
        tx.onerror = tx.onabort = () => reject(tx.error);
        if (value === undefined) tx.objectStore('snapshots').delete(key);
        else tx.objectStore('snapshots').put(value, key);
      });
    } finally {
      db.close();
    }
  };
  return {
    list: async () => {
      const db = await open();
      if (!db) return [];
      try {
        return await new Promise<unknown[]>((resolve, reject) => {
          const request = db
            .transaction('snapshots')
            .objectStore('snapshots')
            .getAll();
          request.onsuccess = () => resolve(request.result as unknown[]);
          request.onerror = () => reject(request.error);
        });
      } finally {
        db.close();
      }
    },
    get: async key => {
      const db = await open();
      if (!db) return null;
      try {
        return await new Promise<unknown>((resolve, reject) => {
          const request = db
            .transaction('snapshots')
            .objectStore('snapshots')
            .get(key);
          request.onsuccess = () => resolve(request.result);
          request.onerror = () => reject(request.error);
        });
      } finally {
        db.close();
      }
    },
    put: (key, value) => change(key, value),
    remove: key => change(key),
  };
}
