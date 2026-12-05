export type LoginRequest = {
  identifier: string;
  password: string;
};

export type LoginResponse = {
  accessToken: string;
  /** Ausente en web: ahí el gateway lo devuelve en la cookie HttpOnly `__session`. */
  refreshToken?: string;
  tokenType: string;
  expiresIn: number;
  refreshExpiresIn: number;
};

export class DeviceAccountError extends Error {
  constructor(
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = 'DeviceAccountError';
  }
}

export type DeviceAccount = {
  username: string;
  sessionState: 'ready' | 'reauth_required' | 'removing';
};

export type DeviceAccountsResponse = {
  accountLimit: number;
  accounts: DeviceAccount[];
  deviceCredential?: string;
};

export type DeviceAccessResponse = {
  username: string;
  accessToken: string;
  expiresIn: number;
  recoveryCodeUsed?: boolean;
  remainingRecoveryCodes?: number;
};

export type RefreshTokenRequest = {
  refreshToken: string;
};

export type LogoutRequest = {
  refreshToken: string;
};

export type GoogleLoginRequest = {
  idToken: string;
};

export type ForgotPasswordRequest = {
  email: string;
};

export type RecoverPasswordRequest = {
  token: string;
  newPassword: string;
};

export type PinLoginRequest = {
  deviceId: string;
  deviceSecret: string;
  pin: string;
};

/**
 * El login con PIN no vence ni pide 2FA, así que configurarlo pide reautenticarse: contraseña
 * actual y, si la cuenta tiene 2FA, el código (si falta, user-service responde
 * `two_factor_code_required`). Las cuentas sin contraseña (Google) reciben `pin_requires_password`.
 */
export type ConfigureDevicePinRequest = {
  deviceId: string;
  pin: string;
  password: string;
  twoFactorCode: string | null;
};

/** El `deviceSecret` se entrega una sola vez: el dispositivo lo guarda para ingresar con PIN. */
export type DevicePinResponse = {
  deviceId: string;
  deviceSecret: string;
};

/**
 * `POST /auth/login` con 2FA activo: la contraseña fue correcta pero falta el
 * segundo factor. No trae tokens; `challengeToken` solo sirve para
 * `POST /auth/two-factor` y vence en `expiresIn` segundos.
 */
export type TwoFactorChallengeResponse = {
  twoFactorRequired: true;
  challengeToken: string;
  expiresIn: number;
};

/** `code` es el TOTP de la app autenticadora o un código de recuperación. */
export type TwoFactorLoginRequest = {
  challengeToken: string;
  code: string;
};

/** La sesión, más cuántos códigos de recuperación quedan si se usó uno. */
export type TwoFactorLoginResponse = LoginResponse & {
  recoveryCodeUsed: boolean;
  remainingRecoveryCodes: number;
};
