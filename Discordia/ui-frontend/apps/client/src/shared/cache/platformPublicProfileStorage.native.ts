import {Directory, File, Paths} from 'expo-file-system';
import {randomUUID} from 'expo-crypto';
import {blobBytes} from './blobBytes';

import type {
  PublicProfileSnapshot,
  PublicProfileStorage,
  StoredThumbnail,
} from './PublicProfileCacheStore';

type ThumbnailIndex = Record<
  string,
  {fileName: string; bytes: number; uploadId: string}
>;
type ProfileIndex = Record<string, PublicProfileSnapshot>;

/** Directorio propio: independiente de `discordia-profile-cache`. */
const directory = new Directory(
  Paths.document,
  'discordia-public-profile-cache',
);
const profilesFile = new File(directory, 'profiles.json');
const thumbnailsFile = new File(directory, 'thumbnails.json');

function ensureDirectory() {
  if (!directory.exists) {
    directory.create({idempotent: true, intermediates: true});
  }
}

async function parseFile<T>(file: File, fallback: T): Promise<T> {
  if (!file.exists) return fallback;
  try {
    return JSON.parse(await file.text()) as T;
  } catch {
    return fallback;
  }
}

async function profiles(): Promise<ProfileIndex> {
  ensureDirectory();
  return parseFile(profilesFile, {});
}

async function thumbnails(): Promise<ThumbnailIndex> {
  ensureDirectory();
  return parseFile(thumbnailsFile, {});
}

function thumbnailName(username: string, mimeType: string) {
  const extension =
    mimeType === 'image/png'
      ? 'png'
      : mimeType === 'image/webp'
        ? 'webp'
        : 'jpg';
  return `${encodeURIComponent(username)}-${randomUUID()}.${extension}`;
}

/** Archivos de documentos para conservar miniaturas públicas entre aperturas. */
export class FilePublicProfileStorage implements PublicProfileStorage {
  async getProfile(username: string): Promise<PublicProfileSnapshot | null> {
    return (await profiles())[username] ?? null;
  }

  async listProfiles(): Promise<PublicProfileSnapshot[]> {
    return Object.values(await profiles());
  }

  async putProfile(snapshot: PublicProfileSnapshot): Promise<void> {
    const index = await profiles();
    index[snapshot.username] = snapshot;
    profilesFile.write(JSON.stringify(index));
  }

  async deleteProfile(username: string): Promise<void> {
    const index = await profiles();
    delete index[username];
    profilesFile.write(JSON.stringify(index));
  }

  async getThumbnail(username: string): Promise<StoredThumbnail | null> {
    const entry = (await thumbnails())[username];
    if (!entry) return null;
    const file = new File(directory, entry.fileName);
    return file.exists
      ? {uri: file.uri, bytes: entry.bytes, uploadId: entry.uploadId}
      : null;
  }

  async putThumbnail(
    username: string,
    blob: Blob,
    uploadId: string,
  ): Promise<StoredThumbnail> {
    const index = await thumbnails();
    const fileName = thumbnailName(username, blob.type);
    const previous = index[username];
    const file = new File(directory, fileName);
    try {
      file.write(await blobBytes(blob));
      index[username] = {fileName, bytes: blob.size, uploadId};
      thumbnailsFile.write(JSON.stringify(index));
    } catch (error) {
      if (file.exists) file.delete();
      throw error;
    }
    if (previous) {
      const old = new File(directory, previous.fileName);
      if (old.exists) old.delete();
    }
    return {uri: file.uri, bytes: blob.size, uploadId};
  }

  async deleteThumbnail(username: string): Promise<void> {
    const index = await thumbnails();
    const entry = index[username];
    if (!entry) return;
    const file = new File(directory, entry.fileName);
    if (file.exists) file.delete();
    delete index[username];
    thumbnailsFile.write(JSON.stringify(index));
  }

  async listThumbnailSizes(): Promise<Record<string, number>> {
    const index = await thumbnails();
    return Object.fromEntries(
      Object.entries(index).map(([username, thumbnail]) => [
        username,
        thumbnail.bytes,
      ]),
    );
  }
}

export const platformPublicProfileStorage = new FilePublicProfileStorage();
