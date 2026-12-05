import type {AvatarCrop, CompactProfile} from '@discordia/contracts';

export type ProfileMetadata = Omit<CompactProfile, 'photo'>;

/** Registro persistido por cuenta. Las credenciales pertenecen a AuthProvider. */
export type AvatarAttemptSnapshot = {
  uploadId: string;
  confirmedUploadId: string | null;
  crop: AvatarCrop | null;
  nextCheckAt: number;
  visible: boolean;
};

export type SessionSnapshot = {
  username: string;
  lastUsed: number;
  profile?: ProfileMetadata;
  avatarAttempt?: AvatarAttemptSnapshot;
};

export type StoredAvatar = {uri: string; bytes: number; uploadId?: string};

/** Operaciones primitivas; las reglas de consistencia viven en ProfileCache. */
export interface SessionStorage {
  getSession(username: string): Promise<SessionSnapshot | null>;
  listSessions(): Promise<SessionSnapshot[]>;
  putSession(snapshot: SessionSnapshot): Promise<void>;
  deleteSession(username: string): Promise<void>;
  deleteAccount(username: string): Promise<void>;
  getAvatar(username: string): Promise<StoredAvatar | null>;
  putAvatar(
    username: string,
    blob: Blob,
    uploadId?: string,
  ): Promise<StoredAvatar | null>;
  deleteAvatar(username: string): Promise<void>;
  listAvatarSizes(): Promise<Record<string, number>>;
}
