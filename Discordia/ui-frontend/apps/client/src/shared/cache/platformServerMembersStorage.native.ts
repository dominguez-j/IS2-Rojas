import {Directory, File, Paths} from 'expo-file-system';
import type {ServerMembersStorage} from './ServerMembersCache';

const directory = new Directory(
  Paths.document,
  'discordia-server-members-cache',
);
const file = new File(directory, 'members.json');
async function read(): Promise<Record<string, unknown>> {
  if (!directory.exists)
    directory.create({idempotent: true, intermediates: true});
  if (!file.exists) return {};
  try {
    const value: unknown = JSON.parse(await file.text());
    return value && typeof value === 'object' && !Array.isArray(value)
      ? (value as Record<string, unknown>)
      : {};
  } catch {
    return {};
  }
}
export const platformServerMembersStorage: ServerMembersStorage = {
  get: async key => (await read())[key] ?? null,
  list: async () => Object.values(await read()),
  put: async (key, value) => {
    const entries = await read();
    entries[key] = value;
    file.write(JSON.stringify(entries));
  },
  remove: async key => {
    const entries = await read();
    delete entries[key];
    file.write(JSON.stringify(entries));
  },
};
