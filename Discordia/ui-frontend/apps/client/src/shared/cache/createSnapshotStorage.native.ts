import {Directory, File, Paths} from 'expo-file-system';
import type {SnapshotStorage} from './SnapshotStorage';

export function createSnapshotStorage(name: string): SnapshotStorage {
  const directory = new Directory(Paths.document, name);
  const fileFor = (key: string) => {
    if (!directory.exists)
      directory.create({idempotent: true, intermediates: true});
    return new File(directory, encodeURIComponent(key) + '.json');
  };
  return {
    list: async () => {
      if (!directory.exists) return [];
      const values = await Promise.all(
        directory
          .list()
          .filter(entry => entry instanceof File)
          .map(async entry => {
            try {
              return JSON.parse(await (entry as File).text()) as unknown;
            } catch {
              return null;
            }
          }),
      );
      return values.filter(value => value !== null);
    },
    get: async key => {
      const file = fileFor(key);
      if (!file.exists) return null;
      try {
        return JSON.parse(await file.text()) as unknown;
      } catch {
        return null;
      }
    },
    put: async (key, value) => {
      fileFor(key).write(JSON.stringify(value));
    },
    remove: async key => {
      const file = fileFor(key);
      if (file.exists) file.delete();
    },
  };
}
