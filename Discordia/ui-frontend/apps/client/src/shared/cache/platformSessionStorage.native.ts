import {Directory, File, Paths} from 'expo-file-system';
import {blobBytes} from './blobBytes';

import type {SessionSnapshot, SessionStorage, StoredAvatar} from './CacheStore';

type AvatarIndex = Record<
  string,
  {fileName: string; bytes: number; uploadId?: string}
>;
type SessionIndex = Record<string, SessionSnapshot>;
type LegacyEntry = {
  username: string;
  alias: string;
  state: NonNullable<SessionSnapshot['profile']>['state'];
  fallbackColor: string;
  lastUsed: number;
  avatarFile?: string;
  avatarBytes: number;
};

const directory = new Directory(Paths.document, 'discordia-profile-cache');
const sessionsFile = new File(directory, 'sessions.json');
const avatarsFile = new File(directory, 'avatars.json');
const legacyFile = new File(directory, 'profiles.json');

function ensureDirectory() {
  if (!directory.exists)
    directory.create({idempotent: true, intermediates: true});
}

async function parseFile<T>(file: File, fallback: T): Promise<T> {
  if (!file.exists) return fallback;
  try {
    return JSON.parse(await file.text()) as T;
  } catch {
    return fallback;
  }
}

async function migrate() {
  ensureDirectory();
  if (sessionsFile.exists || !legacyFile.exists) return;
  const legacy = await parseFile<Record<string, LegacyEntry>>(legacyFile, {});
  const sessions: SessionIndex = {};
  const avatars: AvatarIndex = {};
  for (const entry of Object.values(legacy)) {
    sessions[entry.username] = {
      username: entry.username,
      lastUsed: entry.lastUsed,
      profile: {
        username: entry.username,
        alias: entry.alias,
        description: '',
        state: entry.state,
        fallbackColor: entry.fallbackColor,
      },
    };
    if (entry.avatarFile)
      avatars[entry.username] = {
        fileName: entry.avatarFile,
        bytes: entry.avatarBytes,
      };
  }
  avatarsFile.write(JSON.stringify(avatars));
  sessionsFile.write(JSON.stringify(sessions));
  legacyFile.delete();
}

async function sessions(): Promise<SessionIndex> {
  await migrate();
  return parseFile(sessionsFile, {});
}

async function avatars(): Promise<AvatarIndex> {
  await migrate();
  return parseFile(avatarsFile, {});
}

function avatarName(username: string, mimeType: string, uploadId?: string) {
  const extension =
    mimeType === 'image/png'
      ? 'png'
      : mimeType === 'image/webp'
        ? 'webp'
        : 'jpg';
  const suffix = uploadId ? `-${encodeURIComponent(uploadId)}` : '';
  return `${encodeURIComponent(username)}${suffix}.${extension}`;
}

/** Archivos de documentos para que Android/iOS conserven la caché entre aperturas. */
export class FileSessionStorage implements SessionStorage {
  async getSession(username: string): Promise<SessionSnapshot | null> {
    return (await sessions())[username] ?? null;
  }

  async listSessions(): Promise<SessionSnapshot[]> {
    return Object.values(await sessions());
  }

  async putSession(snapshot: SessionSnapshot): Promise<void> {
    const index = await sessions();
    index[snapshot.username] = snapshot;
    sessionsFile.write(JSON.stringify(index));
  }

  async deleteSession(username: string): Promise<void> {
    const index = await sessions();
    delete index[username];
    sessionsFile.write(JSON.stringify(index));
  }

  async deleteAccount(username: string): Promise<void> {
    await this.deleteAvatar(username);
    await this.deleteSession(username);
  }

  async getAvatar(username: string): Promise<StoredAvatar | null> {
    const entry = (await avatars())[username];
    if (!entry) return null;
    const file = new File(directory, entry.fileName);
    return file.exists
      ? {uri: file.uri, bytes: entry.bytes, uploadId: entry.uploadId}
      : null;
  }

  async putAvatar(
    username: string,
    blob: Blob,
    uploadId?: string,
  ): Promise<StoredAvatar> {
    const index = await avatars();
    const previous = index[username];
    const fileName = avatarName(username, blob.type, uploadId);
    const file = new File(directory, fileName);
    file.write(await blobBytes(blob));
    index[username] = {fileName, bytes: blob.size, uploadId};
    avatarsFile.write(JSON.stringify(index));
    if (previous && previous.fileName !== fileName) {
      const old = new File(directory, previous.fileName);
      if (old.exists) old.delete();
    }
    return {uri: file.uri, bytes: blob.size, uploadId};
  }

  async deleteAvatar(username: string): Promise<void> {
    const index = await avatars();
    const entry = index[username];
    if (!entry) return;
    const file = new File(directory, entry.fileName);
    if (file.exists) file.delete();
    delete index[username];
    avatarsFile.write(JSON.stringify(index));
  }

  async listAvatarSizes(): Promise<Record<string, number>> {
    const index = await avatars();
    return Object.fromEntries(
      Object.entries(index).map(([username, avatar]) => [
        username,
        avatar.bytes,
      ]),
    );
  }
}

export const platformSessionStorage = new FileSessionStorage();
