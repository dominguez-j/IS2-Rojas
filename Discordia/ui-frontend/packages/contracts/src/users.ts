export type CreateUserRequest = {
  email: string;
  username: string;
  password: string;
};

/** Valor de respaldo si un mock o una respuesta incompleta omite el color. */
export const DEFAULT_AVATAR_FALLBACK_COLOR = '#5865F2';

export type UserState = 'online' | 'idle' | 'hidden' | 'do-not-disturb';

export type UserResponse = {
  email: string;
  username: string;
  createdAt: string;
};

export type UserProfile = {
  profileId: string;
  username: string;
  alias: string;
  email: string;
  description: string;
  photo: string;
  /** Identificador del avatar vigente; el uploadId de una carga pendiente todavía no sirve para PATCH. */
  avatarUploadId?: string | null;
  avatarCrop?: AvatarCrop | null;
  fallbackColor?: string;
  createdAt: string;
  statusText: string;
  /**
   * Estado visible, 1:1 con `UserProfileState` de user-service (ONLINE, IDLE,
   * DO_NOT_DISTURB, HIDDEN). No existe `offline`: la conexión no es un estado
   * de perfil, y "no molestar" es un state (`'do-not-disturb'`), no una
   * bandera aparte.
   */
  state: UserState;
  /**
   * Origen del estado (solo en el perfil propio). `INACTIVITY` marca el ausente que puso el
   * cliente por inactividad: es el único que se revierte solo al volver la actividad.
   */
  stateSource?: UserProfileStateSource;
};

/** Datos de identidad y presencia que se pueden mostrar antes del perfil completo. */
export type CompactProfile = {
  username: string;
  alias: string;
  description: string;
  state: UserProfile['state'];
  fallbackColor: string;
  photo: string | null;
  avatarCrop?: AvatarCrop | null;
};

/**
 * Estado de perfil tal como lo modela user-service (`UserProfileState`). El
 * cliente lo usa igual: "Invisible" del selector de disponibilidad es `HIDDEN`.
 */
export type UserProfileState = 'ONLINE' | 'DO_NOT_DISTURB' | 'IDLE' | 'HIDDEN';

/**
 * Origen del estado en user-service: `MANUAL` (elegido por el usuario) o `INACTIVITY` (ausente
 * automático). Un cambio por inactividad nunca pisa una elección manual, aunque venga de otro
 * dispositivo: user-service lo ignora y devuelve el estado vigente.
 */
export type UserProfileStateSource = 'MANUAL' | 'INACTIVITY';

export type UserProfileMetadata = {
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
};

/**
 * Respuesta real de `GET/PATCH /users/profiles/{username}` (gateway →
 * user-service). `email` solo viene incluido cuando quien consulta es
 * propietario del perfil. No tiene campo de foto/avatar: eso se resuelve con
 * los endpoints de avatar de user-service (ver `mapUserProfileResponse.ts`).
 */
export type UserProfileResponse = {
  profileId: string;
  username: string;
  alias: string;
  description: string;
  state: UserProfileState;
  /** Texto de estado personalizado; `null` cuando el perfil nunca lo tuvo. */
  statusText: string | null;
  metadata: UserProfileMetadata;
  email?: string;
  /** Solo para el propietario del perfil. */
  stateSource?: UserProfileStateSource;
};

/**
 * Body parcial de `PATCH /users/profiles/{username}`. Alias: 3-22
 * caracteres. Descripción: máximo 2000. statusText: máximo 64.
 */
export type UpdateUserProfileRequest = {
  alias?: string;
  description?: string;
  state?: UserProfileState;
  /** Requiere `state`. `INACTIVITY` solo con `IDLE` o para volver a `ONLINE`. */
  stateSource?: UserProfileStateSource;
  statusText?: string;
  avatarCrop?: AvatarCrop & {uploadId: string};
};

export type AvatarCrop = {
  width: number;
  height: number;
  centerX: number;
  centerY: number;
  radius: number;
};

/** Mismas desigualdades enteras que valida user-service para el círculo. */
export function isValidAvatarCrop(crop: AvatarCrop): boolean {
  const {width, height, centerX, centerY, radius} = crop;
  if (
    ![width, height, centerX, centerY, radius].every(Number.isInteger) ||
    width < 1 ||
    width > 100000 ||
    height < 1 ||
    height > 100000 ||
    centerX < 0 ||
    centerX > 10000 ||
    centerY < 0 ||
    centerY > 10000 ||
    radius < 1 ||
    radius > 10000
  )
    return false;
  const scaledRadius = Math.min(width, height) * radius;
  const x = 2 * width * centerX;
  const y = 2 * height * centerY;
  return (
    scaledRadius <= x &&
    x <= 2 * width * 10000 - scaledRadius &&
    scaledRadius <= y &&
    y <= 2 * height * 10000 - scaledRadius
  );
}

export type AvatarResponse = {
  uploadId: string | null;
  url: string | null;
  expiresAt: string | null;
  fallbackColor: string;
  crop?: AvatarCrop | null;
};

/**
 * Respuesta de `GET /users/profiles/{username}/avatar/thumbnail`.
 *
 * La URL firmada vive pocos minutos y no debe persistirse: el cliente guarda
 * los bytes y el `uploadId` que los identifica. Si el usuario tiene avatar
 * pero todavía no hay un thumbnail servible, `uploadId` y `crop` vienen
 * presentes y los campos de imagen quedan en `null`. Sin avatar, todos los
 * campos de imagen y `uploadId` son `null`.
 */
export type AvatarThumbnailResponse = {
  uploadId: string | null;
  url: string | null;
  expiresAt: string | null;
  width: number | null;
  height: number | null;
  crop?: AvatarCrop | null;
  fallbackColor: string;
};

export type AvatarAttemptResponse = {
  uploadId: string;
  status: 'UNCONFIRMED' | 'VALID' | 'REJECTED' | 'EXPIRED';
  reason: string | null;
  requestedAt: string;
  expiresAt: string;
  confirmationDeadline: string;
};

export type AvatarUploadResponse = {
  uploadId: string;
  method: 'PUT';
  url: string;
  expiresAt: string;
  headers: Record<string, string>;
};

export function mapUserProfileStateToState(
  state: UserProfileState,
): Pick<UserProfile, 'state'> {
  switch (state) {
    case 'HIDDEN':
      return {state: 'hidden'};
    case 'IDLE':
      return {state: 'idle'};
    case 'DO_NOT_DISTURB':
      return {state: 'do-not-disturb'};
    default:
      return {state: 'online'};
  }
}

/**
 * Estado del cliente → `UserProfileState` del PATCH. Todo estado del cliente
 * tiene equivalente en el back: no hay estado local que omitir.
 */
export function mapStateToUserProfileState(
  state: UserProfile['state'],
): UserProfileState {
  switch (state) {
    case 'do-not-disturb':
      return 'DO_NOT_DISTURB';
    case 'hidden':
      return 'HIDDEN';
    case 'idle':
      return 'IDLE';
    default:
      return 'ONLINE';
  }
}

/**
 * Perfil público de un usuario (sin email ni datos privados).
 *
 * Refleja `PublicUserResponse` de user-service: solo `userId`, `username` y
 * `createdAt`. La descripción y el estado (`alias`, `description`, `state`)
 * viven en `UserProfileResponse`, que se consulta por **username** y no por
 * `userId`: `profileId` es un UUID propio, distinto del `userId`.
 *
 * Por eso la lista de miembros no puede mostrar foto, descripción ni
 * presencia. `photo` y `statusText` no existen en el backend.
 *
 * TODO: reemplazar por un batch de perfiles cuando user-service lo publique
 * (`GET /users/profiles/{username}`), para resolver los miembros con una sola
 * petición en lugar de N.
 */
export type PublicUserProfile = {
  userId: string;
  username: string;
  createdAt: string;
};

/** `GET /users/me/two-factor`. */
export type TwoFactorStatusResponse = {
  enabled: boolean;
  remainingRecoveryCodes: number;
};

/**
 * `POST /users/me/two-factor/setup`: secreto pendiente hasta confirmarlo con un
 * código. `otpauthUri` es lo que va en el QR.
 */
export type TwoFactorSetupResponse = {
  secret: string;
  otpauthUri: string;
};

export type ConfirmTwoFactorRequest = {
  code: string;
};

/** Desactivar el 2FA o regenerar los códigos se confirma con la contraseña. */
export type TwoFactorPasswordRequest = {
  password: string;
};

/** Códigos de recuperación `xxxx-xxxx`: el backend los entrega una sola vez. */
export type RecoveryCodesResponse = {
  recoveryCodes: string[];
};
