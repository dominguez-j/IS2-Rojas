import {createContext, useContext} from 'react';
import type {DeviceAccountsState} from './useDeviceAccounts';
import type {ApiClient} from '@discordia/api-client';

export type AuthStatus = 'loading' | 'authenticated' | 'unauthenticated';

export type SignUpInput = {
  email: string;
  username: string;
  password: string;
};

export type ConfigureDevicePinInput = {
  pin: string;
  password: string;
  /** Solo si la cuenta tiene 2FA. */
  twoFactorCode?: string;
};

/** `two-factor-required`: la contraseña fue correcta y falta `verifyTwoFactor`. */
export type SignInResult = 'authenticated' | 'two-factor-required';

export type TwoFactorLoginOutcome = {
  recoveryCodeUsed: boolean;
  remainingRecoveryCodes: number;
};

export type AuthContextValue = {
  apiClient: ApiClient;
  deviceAccounts?: DeviceAccountsState;
  deviceSessionRevision?: number;
  selectDeviceAccount?: (
    username: string,
  ) => Promise<'authenticated' | 'reauth-required'>;
  refreshDeviceAccounts?: () => Promise<void>;
  removeDeviceAccount?: (username: string) => Promise<void>;
  status: AuthStatus;
  /**
   * La sesión caducó estando adentro (el refresh o el access token dejaron de
   * servir) o al arrancar con tokens guardados. Distingue la caducidad del
   * arranque en frío, para redirigir a login en vez de a welcome.
   */
  sessionExpired: boolean;
  /**
   * Username resuelto al iniciar sesión: directamente del identificador si
   * fue username, o desde el endpoint público por el subject del token si fue
   * email. `null` si no se pudo resolver.
   */
  username: string | null;
  signIn: (
    identifier: string,
    password: string,
    expectedUsername?: string,
  ) => Promise<SignInResult>;
  /**
   * Segundo paso del login con 2FA (`POST /auth/two-factor`) con el TOTP o un
   * código de recuperación. Lanza `InvalidTwoFactorCodeError` si el código no
   * sirve y `TwoFactorChallengeExpiredError` si hay que volver a loguearse.
   */
  verifyTwoFactor: (code: string) => Promise<TwoFactorLoginOutcome>;
  /** Hay un login esperando el segundo factor. */
  twoFactorPending: boolean;
  /** Descarta el login a medio camino (volver al formulario de contraseña). */
  cancelTwoFactor: () => void;
  /** Canjea el idToken de Google por la sesión de Discordia (`POST /auth/google`). */
  signInWithGoogle: (
    idToken: string,
    expectedUsername?: string,
  ) => Promise<void>;
  /**
   * Ingreso con PIN (`POST /auth/pin`) usando el secreto guardado en este
   * dispositivo. Lanza `PinLockedError` si el PIN quedó bloqueado.
   */
  signInWithPin: (pin: string, expectedUsername?: string) => Promise<void>;
  /** Asocia un PIN a la cuenta en este dispositivo (`POST /users/me/device-pins`). */
  configureDevicePin: (input: ConfigureDevicePinInput) => Promise<void>;
  /** La plataforma permite ingresar con PIN (solo mobile). */
  devicePinSupported: boolean;
  /** Este dispositivo tiene un PIN configurado. */
  hasDevicePin: boolean;
  signUp: (input: SignUpInput) => Promise<void>;
  signOut: () => Promise<void>;
  forgotPassword: (email: string) => Promise<void>;
  recoverPassword: (token: string, newPassword: string) => Promise<void>;
};

export const AuthContext = createContext<AuthContextValue | undefined>(
  undefined,
);

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);

  if (!context) {
    throw new Error('useAuth debe usarse dentro de <AuthProvider>.');
  }

  return context;
}
