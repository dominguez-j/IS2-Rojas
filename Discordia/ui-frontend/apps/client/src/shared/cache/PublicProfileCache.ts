import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {publicProfileMetadataSchema} from './publicProfileSchema';
import type {
  CachedPublicProfile,
  CachedThumbnail,
  ThumbnailPresentation,
  PublicProfileMetadata,
  ProfileMetadata,
  PublicProfileSnapshot,
  PublicProfileStorage,
} from './PublicProfileCacheStore';

/** Presupuesto independiente del perfil propio: miniaturas públicas de todo el cliente. */
export const PUBLIC_PROFILE_CACHE_LIMIT_BYTES = 100_000_000;

export function publicProfilesToEvict(
  profiles: PublicProfileSnapshot[],
  thumbnailSizes: Record<string, number>,
  limit = PUBLIC_PROFILE_CACHE_LIMIT_BYTES,
): string[] {
  let total = profiles.reduce(
    (bytes, profile) =>
      bytes +
      JSON.stringify(profile).length * 2 +
      (thumbnailSizes[profile.username] ?? 0),
    0,
  );
  const evicted: string[] = [];
  for (const profile of [...profiles].sort((a, b) => a.lastUsed - b.lastUsed)) {
    if (total <= limit) break;
    total -=
      JSON.stringify(profile).length * 2 +
      (thumbnailSizes[profile.username] ?? 0);
    evicted.push(profile.username);
  }
  return evicted;
}

export interface PublicProfileCacheAccess {
  get(): Promise<CachedPublicProfile | null>;
  saveProfile(profile: PublicProfileMetadata): Promise<void>;
  saveThumbnail(blob: Blob, uploadId: string): Promise<string | null>;
  removeThumbnail(): Promise<void>;
  remove(): Promise<void>;
}

/**
 * Coordina metadatos livianos y miniaturas de perfiles públicos. Es
 * independiente de `ProfileCache`: no comparte base de datos, directorio ni
 * presupuesto con el perfil propio.
 */
export class PublicProfileCache {
  private readonly profiles = new Map<string, PublicProfileCacheEntry>();
  private pending: Promise<unknown> = Promise.resolve();

  constructor(
    private readonly storage: PublicProfileStorage,
    private readonly limitBytes = PUBLIC_PROFILE_CACHE_LIMIT_BYTES,
  ) {}

  forUser(username: string): PublicProfileCacheEntry {
    const key = username.toLowerCase();
    let profile = this.profiles.get(key);
    if (!profile) {
      profile = new PublicProfileCacheEntry(key, this, this.storage);
      this.profiles.set(key, profile);
    }
    return profile;
  }

  touch(username: string): Promise<PublicProfileSnapshot | null> {
    return this.serial(async () => {
      const snapshot = await this.storage.getProfile(username);
      if (snapshot) {
        await this.storage.putProfile({
          ...snapshot,
          lastUsed: await this.nextUsageTime(),
        });
      }
      return snapshot;
    });
  }

  async nextUsageTime(): Promise<number> {
    const profiles = await this.storage.listProfiles();
    return profiles.reduce(
      (latest, profile) => Math.max(latest, profile.lastUsed + 1),
      Date.now(),
    );
  }

  write<T>(operation: () => Promise<T>): Promise<T> {
    return this.serial(async () => {
      const result = await operation();
      const profiles = await this.storage.listProfiles();
      const sizes = await this.storage.listThumbnailSizes();
      const knownProfiles = new Set(profiles.map(profile => profile.username));
      for (const username of Object.keys(sizes)) {
        if (!knownProfiles.has(username)) {
          await this.storage.deleteThumbnail(username);
        }
      }
      for (const username of publicProfilesToEvict(
        profiles,
        sizes,
        this.limitBytes,
      )) {
        await this.storage.deleteProfile(username);
        await this.storage.deleteThumbnail(username);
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

/** Vista de un único perfil público. */
export class PublicProfileCacheEntry implements PublicProfileCacheAccess {
  constructor(
    private readonly username: string,
    private readonly owner: PublicProfileCache,
    private readonly storage: PublicProfileStorage,
  ) {}

  async get(): Promise<CachedPublicProfile | null> {
    const snapshot = await this.owner.touch(this.username);
    return this.read(snapshot);
  }

  saveProfile(profile: PublicProfileMetadata): Promise<void> {
    return this.owner.write(async () => {
      const normalized = publicProfileMetadataSchema.parse({
        ...profile,
        username: this.username,
        avatarCrop: profile.avatarCrop ?? null,
        avatarUploadId: profile.avatarUploadId ?? null,
      });
      const previous = await this.storage.getProfile(this.username);
      if (
        (previous?.thumbnail?.avatarUploadId ??
          previous?.profile?.avatarUploadId) !== normalized.avatarUploadId
      ) {
        await this.storage.deleteThumbnail(this.username);
      }
      await this.storage.putProfile({
        username: this.username,
        lastUsed: await this.owner.nextUsageTime(),
        profile: normalized,
      });
    });
  }

  saveThumbnail(blob: Blob, uploadId: string): Promise<string | null> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getProfile(this.username);
      if (!snapshot?.profile || snapshot.profile.avatarUploadId !== uploadId) {
        return null;
      }
      const stored = await this.storage.putThumbnail(
        this.username,
        blob,
        uploadId,
      );
      await this.storage.putProfile({
        ...snapshot,
        lastUsed: await this.owner.nextUsageTime(),
      });
      return stored?.uri ?? null;
    });
  }

  saveMetadata(metadata: ProfileMetadata): Promise<void> {
    return this.owner.write(async () => {
      const previous = await this.storage.getProfile(this.username);
      const profile = publicProfileMetadataSchema.parse({
        avatarUploadId: null,
        avatarCrop: null,
        fallbackColor: DEFAULT_AVATAR_FALLBACK_COLOR,
        ...previous?.profile,
        ...metadata,
        username: this.username,
      });
      await this.storage.putProfile({
        ...previous,
        username: this.username,
        lastUsed: await this.owner.nextUsageTime(),
        profile,
      });
    });
  }

  async getThumbnail(): Promise<CachedThumbnail | null> {
    const snapshot = await this.owner.touch(this.username);
    return this.readThumbnail(snapshot);
  }

  async hasRefreshedThumbnail(): Promise<boolean> {
    return Boolean((await this.storage.getProfile(this.username))?.thumbnail);
  }

  updateThumbnailPresentation(thumbnail: ThumbnailPresentation): Promise<void> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getProfile(this.username);
      await this.storage.putProfile({
        ...snapshot,
        username: this.username,
        lastUsed: await this.owner.nextUsageTime(),
        thumbnail,
      });
    });
  }

  saveRefreshedThumbnail(
    presentation: ThumbnailPresentation,
    blob: Blob | null,
    isCurrent: () => boolean,
  ): Promise<CachedThumbnail | null> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getProfile(this.username);
      const lastUsed = await this.owner.nextUsageTime();
      if (!isCurrent()) return null;

      let thumbnailUri: string | null = null;
      if (blob && presentation.avatarUploadId) {
        const stored = await this.storage.putThumbnail(
          this.username,
          blob,
          presentation.avatarUploadId,
        );
        if (!stored) throw new Error('No se pudo guardar la miniatura.');
        thumbnailUri = stored.uri;
      } else {
        await this.storage.deleteThumbnail(this.username);
      }

      await this.storage.putProfile({
        ...snapshot,
        username: this.username,
        lastUsed,
        thumbnail: presentation,
      });
      return {...presentation, thumbnailUri};
    });
  }

  removeThumbnail(): Promise<void> {
    return this.owner.write(() => this.storage.deleteThumbnail(this.username));
  }

  remove(): Promise<void> {
    return this.owner.write(() => this.storage.deleteProfile(this.username));
  }

  private async read(
    snapshot: PublicProfileSnapshot | null,
  ): Promise<CachedPublicProfile | null> {
    const parsed = publicProfileMetadataSchema.safeParse(snapshot?.profile);
    if (
      !parsed.success ||
      parsed.data.username.toLowerCase() !== this.username
    ) {
      return null;
    }
    const thumbnail = await this.readThumbnail(snapshot);
    return {
      ...parsed.data,
      ...thumbnail,
      thumbnailUri: thumbnail?.thumbnailUri ?? null,
    };
  }

  private async readThumbnail(
    snapshot: PublicProfileSnapshot | null,
  ): Promise<CachedThumbnail | null> {
    const presentation = snapshot?.thumbnail ?? snapshot?.profile;
    if (!presentation) return null;
    const {avatarUploadId, avatarCrop, fallbackColor} = presentation;
    const thumbnail = await this.storage
      .getThumbnail(this.username)
      .catch(() => null);
    return {
      avatarUploadId,
      avatarCrop,
      fallbackColor,
      thumbnailUri:
        thumbnail?.uploadId === avatarUploadId ? thumbnail.uri : null,
    };
  }
}
