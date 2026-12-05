import type {AvatarCrop, UserProfile} from '@discordia/contracts';

/**
 * Datos livianos de un perfil público. Nunca incluye URLs firmadas: la imagen
 * vive como bytes aparte y se identifica por `avatarUploadId`.
 */
export type PublicProfileMetadata = {
  username: string;
  profileId: string;
  alias: string;
  description: string;
  state: UserProfile['state'];
  statusText: string;
  createdAt: string;
  fallbackColor: string;
  avatarUploadId: string | null;
  avatarCrop: AvatarCrop | null;
};

export type ProfileMetadata = Omit<
  PublicProfileMetadata,
  'avatarUploadId' | 'avatarCrop' | 'fallbackColor'
>;
export type ThumbnailPresentation = Pick<
  PublicProfileMetadata,
  'avatarUploadId' | 'avatarCrop' | 'fallbackColor'
>;
export type CachedThumbnail = ThumbnailPresentation & {
  thumbnailUri: string | null;
};

export type PublicProfileSnapshot = {
  username: string;
  lastUsed: number;
  profile?: PublicProfileMetadata;
  thumbnail?: ThumbnailPresentation;
};

/** Miniatura persistida; `uploadId` permite descartarla si cambió el avatar. */
export type StoredThumbnail = {uri: string; bytes: number; uploadId: string};

/** Perfil público listo para una superficie minimizada. */
export type CachedPublicProfile = PublicProfileMetadata & {
  thumbnailUri: string | null;
};

/** Operaciones primitivas; las reglas de consistencia viven en PublicProfileCache. */
export interface PublicProfileStorage {
  getProfile(username: string): Promise<PublicProfileSnapshot | null>;
  listProfiles(): Promise<PublicProfileSnapshot[]>;
  putProfile(snapshot: PublicProfileSnapshot): Promise<void>;
  deleteProfile(username: string): Promise<void>;
  getThumbnail(username: string): Promise<StoredThumbnail | null>;
  putThumbnail(
    username: string,
    blob: Blob,
    uploadId: string,
  ): Promise<StoredThumbnail | null>;
  deleteThumbnail(username: string): Promise<void>;
  listThumbnailSizes(): Promise<Record<string, number>>;
}
