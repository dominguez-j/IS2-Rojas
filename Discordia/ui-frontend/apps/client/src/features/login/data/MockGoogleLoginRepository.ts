import {
  GoogleLoginUnavailableError,
  type GoogleLoginRepository,
} from '../model/GoogleLogin';

/**
 * Reemplazo temporal mientras el gateway no expone `POST /auth/google`.
 * Responde como si el proveedor no estuviera disponible (CA 3): no inventa
 * tokens porque el gateway los rechazaría y cerraría la sesión enseguida.
 *
 * Cuando el back esté listo, en `src/app/login.tsx` usar
 * `HttpGoogleLoginRepository` y borrar este archivo.
 */
export class MockGoogleLoginRepository implements GoogleLoginRepository {
  async loginWithGoogle(): Promise<void> {
    throw new GoogleLoginUnavailableError(
      'El ingreso con Google todavía no está disponible. Ingresá con tu email y contraseña.',
    );
  }
}
