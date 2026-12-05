import type {CompactProfile} from '@discordia/contracts';

import type {
  AvatarAttemptSnapshot,
  ProfileMetadata,
  SessionStorage,
  StoredAvatar,
} from './CacheStore';
import type {ProfileCache} from './ProfileCache';
import type {Cache} from './Cache';
import {compactProfileSchema} from './compactProfileSchema';

export interface ProfileCacheAccess {
  get(): Promise<CompactProfile | null>;
  saveProfile(profile: ProfileMetadata): Promise<void>;
  saveAvatar(blob: Blob): Promise<string | null>;
  removeAvatar(): Promise<void>;
  readAvatarAttempt?(): Promise<{
    attempt: AvatarAttemptSnapshot;
    uri: string | null;
  } | null>;
  saveAvatarAttempt?(
    attempt: AvatarAttemptSnapshot,
    blob?: Blob,
  ): Promise<void>;
  clearAvatarAttempt?(uploadId: string, discardImage: boolean): Promise<void>;
}

/** Nivel liviano: alias, descripción, presencia y color, sin imagen ni URL temporal. */
export class ProfileMetadataCache implements Cache<string, ProfileMetadata> {
  constructor(
    private readonly owner: ProfileCache,
    private readonly storage: SessionStorage,
  ) {}

  async get(username: string): Promise<ProfileMetadata | null> {
    const snapshot = await this.owner.touch(username);
    const parsed = compactProfileSchema
      .omit({photo: true})
      .safeParse(snapshot?.profile);
    return parsed.success && parsed.data.username === username
      ? parsed.data
      : null;
  }

  put(username: string, profile: ProfileMetadata): Promise<void> {
    return this.owner.write(async () => {
      const previous = await this.storage.getSession(username);
      await this.storage.putSession({
        ...previous,
        username,
        lastUsed: await this.owner.nextUsageTime(),
        profile: {...profile, username},
      });
    });
  }

  remove(username: string): Promise<void> {
    return this.owner.write(() => this.storage.deleteAccount(username));
  }
}

/** Nivel pesado: conserva bytes; nunca persiste URLs firmadas de GCS. */
export class AvatarCache implements Cache<string, StoredAvatar, Blob> {
  constructor(
    private readonly owner: ProfileCache,
    private readonly storage: SessionStorage,
  ) {}

  async get(username: string): Promise<StoredAvatar | null> {
    await this.owner.touch(username);
    return this.storage.getAvatar(username);
  }

  put(username: string, blob: Blob): Promise<void> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getSession(username);
      if (!snapshot?.profile || snapshot.avatarAttempt?.visible) return;
      await this.storage.putAvatar(username, blob);
      await this.storage.putSession({
        ...snapshot,
        lastUsed: await this.owner.nextUsageTime(),
      });
    });
  }

  remove(username: string): Promise<void> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getSession(username);
      if (!snapshot?.avatarAttempt?.visible)
        await this.storage.deleteAvatar(username);
    });
  }
}

/** Vista de perfil de una única cuenta, compuesta de sus dos niveles. */
export class UserProfileCache implements ProfileCacheAccess {
  private readonly metadata: ProfileMetadataCache;
  private readonly avatars: AvatarCache;

  constructor(
    private readonly username: string,
    private readonly owner: ProfileCache,
    private readonly storage: SessionStorage,
  ) {
    this.metadata = new ProfileMetadataCache(owner, storage);
    this.avatars = new AvatarCache(owner, storage);
  }

  async get(): Promise<CompactProfile | null> {
    const profile = await this.metadata.get(this.username);
    if (!profile) return null;
    const saved = await this.readAvatarAttempt();
    const avatar = saved?.attempt.visible
      ? null
      : await this.avatars.get(this.username);
    const parsed = compactProfileSchema.safeParse({
      ...profile,
      ...(saved?.attempt.visible ? {avatarCrop: saved.attempt.crop} : {}),
      photo: saved?.uri ?? avatar?.uri ?? null,
    });
    return parsed.success ? parsed.data : null;
  }

  saveProfile(profile: ProfileMetadata): Promise<void> {
    return this.metadata.put(this.username, profile);
  }

  async readAvatarAttempt() {
    const snapshot = await this.owner.touch(this.username);
    const attempt = snapshot?.avatarAttempt;
    if (!attempt) return null;
    const avatar = attempt.visible
      ? await this.storage.getAvatar(this.username)
      : null;
    return {
      attempt,
      uri: avatar?.uploadId === attempt.uploadId ? avatar.uri : null,
    };
  }

  saveAvatarAttempt(
    attempt: AvatarAttemptSnapshot,
    blob?: Blob,
  ): Promise<void> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getSession(this.username);
      if (!snapshot?.profile) return;
      await this.storage.putSession({
        ...snapshot,
        avatarAttempt: attempt,
        lastUsed: await this.owner.nextUsageTime(),
      });
      if (blob)
        await this.storage.putAvatar(this.username, blob, attempt.uploadId);
    });
  }

  clearAvatarAttempt(uploadId: string, discardImage: boolean): Promise<void> {
    return this.owner.write(async () => {
      const snapshot = await this.storage.getSession(this.username);
      if (snapshot?.avatarAttempt?.uploadId !== uploadId) return;
      if (discardImage && snapshot.avatarAttempt.visible)
        await this.storage.deleteAvatar(this.username);
      const {avatarAttempt: _attempt, ...remaining} = snapshot;
      if (!discardImage && snapshot.avatarAttempt.visible && remaining.profile)
        remaining.profile = {
          ...remaining.profile,
          avatarCrop: snapshot.avatarAttempt.crop,
        };
      if (discardImage && snapshot.avatarAttempt.visible && remaining.profile)
        remaining.profile = {...remaining.profile, avatarCrop: null};
      await this.storage.putSession(remaining);
    });
  }

  async saveAvatar(blob: Blob): Promise<string | null> {
    await this.avatars.put(this.username, blob);
    return (await this.avatars.get(this.username))?.uri ?? null;
  }

  removeAvatar(): Promise<void> {
    return this.avatars.remove(this.username);
  }
}
