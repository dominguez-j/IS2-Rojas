export class GoogleLoginUnavailableError extends Error {
  constructor(
    message = 'No pudimos conectarnos con Google. Probá ingresar con tu email y contraseña.',
  ) {
    super(message);
    this.name = 'GoogleLoginUnavailableError';
  }
}

export class GoogleLoginRejectedError extends Error {
  constructor(message = 'No pudimos validar tu cuenta de Google.') {
    super(message);
    this.name = 'GoogleLoginRejectedError';
  }
}

/**
 * Obtiene un idToken de Google abriendo su pantalla de consentimiento.
 * Devuelve `null` si la persona cancela.
 */
export interface GoogleIdTokenProvider {
  /** Hay client ID configurado para esta plataforma. */
  isAvailable: boolean;
  /** La solicitud a Google ya está armada y se puede abrir. */
  isReady: boolean;
  requestIdToken(): Promise<string | null>;
}

export interface GoogleLoginRepository {
  loginWithGoogle(idToken: string): Promise<void>;
}
