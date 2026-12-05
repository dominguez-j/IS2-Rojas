import type {
  AvatarCrop,
  AvatarResponse,
  CompactProfile,
  UpdateUserProfileRequest,
  UserProfile,
} from '@discordia/contracts';
import type {
  AvatarSelectionValidator,
  PickedAvatarImage,
} from './AvatarImagePicker';

export type {CompactProfile} from '@discordia/contracts';

export const USER_STATUS_TEXT_MAX_LENGTH = 64;
/**
 * El backend valida alias entre 3 y 22 caracteres
 * (`UpdateUserProfileRequest` en user-service). El límite anterior (32) era
 * puramente local y permitía escribir aliases que el PATCH rechazaba con
 * 422; se bajó a 22 para que la UI nunca mande algo inválido.
 */
export const USER_ALIAS_MIN_LENGTH = 3;
export const USER_ALIAS_MAX_LENGTH = 22;
export const USER_DESCRIPTION_MAX_LENGTH = 2000;

export function normalizeUserStatusText(statusText: string): string {
  return statusText.trim().slice(0, USER_STATUS_TEXT_MAX_LENGTH);
}

export function normalizeUserAlias(alias: string): string {
  return alias.trim().slice(0, USER_ALIAS_MAX_LENGTH);
}

export function normalizeUserDescription(description: string): string {
  return description.trim().slice(0, USER_DESCRIPTION_MAX_LENGTH);
}

export function isValidUserAlias(alias: string): boolean {
  const trimmed = alias.trim();
  return (
    !alias.includes('\0') &&
    trimmed.length >= USER_ALIAS_MIN_LENGTH &&
    trimmed.length <= USER_ALIAS_MAX_LENGTH
  );
}

/**
 * Lo que publica un refresh de perfil: primero la copia local (si existe) y
 * después la respuesta del backend. La vista puede mostrar la caché sin
 * esperar a la red y reemplazarla cuando llega el perfil completo.
 */
export type UserProfileSnapshot =
  | {source: 'cache'; profile: CompactProfile}
  | {source: 'remote'; profile: UserProfile};

/**
 * Contrato estructural mínimo de un signal. El design-system no depende del
 * cliente, así que solo necesita poder leer el valor actual.
 */
export type ReadableSignal<T> = {readonly value: T};

export interface ReadableStore<T> {
  readonly value: ReadableSignal<T | null>;
  readonly lastValue: ReadableSignal<T | null>;
  readonly error: ReadableSignal<unknown | null>;
  readonly lastError: ReadableSignal<unknown | null>;
  readonly isLoading: ReadableSignal<boolean>;
}

export type RefreshOutcome<Value, Error = unknown> =
  | {status: 'success'; value: Value}
  | {status: 'error'; error: Error}
  | {status: 'cancelled'};

export type OwnAvatarPresentation = {
  uploadId: string | null;
  uri: string | null;
  crop: AvatarCrop | null;
  pending: boolean;
};

export interface UserProfileRepository {
  /** Estado reactivo del perfil propio. Si falta, el viewmodel usa la API Promise. */
  readonly profileStore?: ReadableStore<UserProfileSnapshot>;
  readonly avatarPresentation?: ReadableSignal<OwnAvatarPresentation | null>;
  setAvatarTrackingActive?(active: boolean): void;
  refreshProfile?(): Promise<RefreshOutcome<UserProfileSnapshot>>;
  clearProfileError?(): void;
  getUserProfile(): Promise<UserProfile>;
  getAvatar?(): Promise<AvatarResponse>;
  getCompactProfile?(): Promise<CompactProfile | null>;
  updateUserProfile(changes: UpdateUserProfileRequest): Promise<UserProfile>;
  validateAvatarSelection?: AvatarSelectionValidator;
  uploadAvatar?(image: PickedAvatarImage): Promise<{uploadId: string} | void>;
  deleteAvatar?(): Promise<void>;
  updateAvatarColor?(color: string): Promise<void>;
}

/**
 * Perfil editable en memoria. Es el mismo shape que `UserProfile`: todo el
 * contenido (alias, descripción, estado, texto de estado) viene del backend vía
 * `GET/PATCH /users/profiles/{username}` y los endpoints de avatar.
 */
export type EditableUserProfile = UserProfile;

export type SaveUserProfileInput = {
  username: string;
  alias: string;
  description: string;
  state: UserProfile['state'];
  fallbackColor?: string;
};

export const USER_IDLE_TIMEOUT_MS = 5 * 60 * 1000;
