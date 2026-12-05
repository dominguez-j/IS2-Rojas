import type {
  ChannelMessagesSnapshot,
  ChannelMessagesStorage,
} from './ChannelMessagesCache';

const DATABASE = 'discordia-channel-messages-cache';
const STORE = 'messages';
function result<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}
async function open(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return null;
  const request = indexedDB.open(DATABASE, 1);
  request.onupgradeneeded = () => request.result.createObjectStore(STORE);
  return result(request);
}
async function read(key?: string): Promise<unknown> {
  const db = await open();
  if (!db) return key === undefined ? [] : null;
  try {
    const store = db.transaction(STORE).objectStore(STORE);
    return await result(key === undefined ? store.getAll() : store.get(key));
  } finally {
    db.close();
  }
}
async function change(
  key: string,
  value?: ChannelMessagesSnapshot,
): Promise<void> {
  const db = await open();
  if (!db) return;
  try {
    const transaction = db.transaction(STORE, 'readwrite');
    const complete = new Promise<void>((resolve, reject) => {
      transaction.oncomplete = () => resolve();
      transaction.onerror = transaction.onabort = () =>
        reject(
          transaction.error ?? new Error('No se pudo guardar el historial.'),
        );
    });
    const store = transaction.objectStore(STORE);
    if (value) store.put(value, key);
    else store.delete(key);
    await complete;
  } finally {
    db.close();
  }
}
export const platformChannelMessagesStorage: ChannelMessagesStorage = {
  list: async () => (await read()) as unknown[],
  get: key => read(key),
  put: (key, value) => change(key, value),
  remove: key => change(key),
};
