import {z} from 'zod';
import {
  MAX_PASSWORD_LENGTH,
  RECOVERY_CODE_REGEX,
  TOTP_CODE_REGEX,
} from '@discordia/contracts';

const TOTP_MESSAGE = 'El código tiene 6 dígitos.';
const RECOVERY_MESSAGE =
  'El código de recuperación tiene el formato xxxx-xxxx.';

/**
 * El mismo campo recibe el TOTP o un código de recuperación; `useRecoveryCode`
 * indica cuál espera la pantalla para validar y mostrar el teclado correcto.
 */
export const TwoFactorLoginSchema = z
  .object({
    useRecoveryCode: z.boolean(),
    code: z.string().trim().min(1, 'Ingresá el código.'),
  })
  .superRefine(({useRecoveryCode, code}, ctx) => {
    const valid = useRecoveryCode
      ? RECOVERY_CODE_REGEX.test(code)
      : TOTP_CODE_REGEX.test(code);
    if (!valid) {
      ctx.addIssue({
        code: 'custom',
        path: ['code'],
        message: useRecoveryCode ? RECOVERY_MESSAGE : TOTP_MESSAGE,
      });
    }
  });

export const TwoFactorConfirmSchema = z.object({
  code: z
    .string()
    .trim()
    .min(1, 'Ingresá el código de la app.')
    .regex(TOTP_CODE_REGEX, TOTP_MESSAGE),
});

export const TwoFactorPasswordSchema = z.object({
  password: z
    .string()
    .min(1, 'Ingresá tu contraseña.')
    .max(
      MAX_PASSWORD_LENGTH,
      `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
    ),
});

export type TwoFactorLoginModel = z.infer<typeof TwoFactorLoginSchema>;
export type TwoFactorConfirmModel = z.infer<typeof TwoFactorConfirmSchema>;
export type TwoFactorPasswordModel = z.infer<typeof TwoFactorPasswordSchema>;

export type TwoFactorStatus = {
  enabled: boolean;
  remainingRecoveryCodes: number;
};

export type TwoFactorSetup = {
  secret: string;
  otpauthUri: string;
};

export type TwoFactorLoginOutcome = {
  recoveryCodeUsed: boolean;
  remainingRecoveryCodes: number;
};

export class InvalidTwoFactorLoginCodeError extends Error {
  constructor(
    message = 'El código es incorrecto o ya venció. Probá con el código nuevo de la app.',
  ) {
    super(message);
    this.name = 'InvalidTwoFactorLoginCodeError';
  }
}

/** Hay que volver al login con email y contraseña. */
export class TwoFactorLoginExpiredError extends Error {
  constructor(attemptsExceeded: boolean) {
    super(
      attemptsExceeded
        ? 'Superaste los intentos permitidos. Volvé a ingresar tu email y contraseña.'
        : 'La verificación venció. Volvé a ingresar tu email y contraseña.',
    );
    this.name = 'TwoFactorLoginExpiredError';
  }
}

export class InvalidSetupCodeError extends Error {
  constructor(
    message = 'El código no coincide. Revisá que la hora del teléfono sea correcta y probá con el código nuevo.',
  ) {
    super(message);
    this.name = 'InvalidSetupCodeError';
  }
}

export class WrongPasswordError extends Error {
  constructor(message = 'La contraseña es incorrecta.') {
    super(message);
    this.name = 'WrongPasswordError';
  }
}

/** Cuentas que solo entran con Google: el 2FA se pide en el login con contraseña. */
export class TwoFactorRequiresPasswordError extends Error {
  constructor(
    message = 'Tu cuenta ingresa con Google y no tiene contraseña: la verificación en dos pasos se pide al ingresar con contraseña.',
  ) {
    super(message);
    this.name = 'TwoFactorRequiresPasswordError';
  }
}

/** El 2FA cambió de estado en otra sesión (p. ej. se activó en otro dispositivo). */
export class TwoFactorStateChangedError extends Error {
  constructor(
    message = 'La verificación en dos pasos cambió desde otro dispositivo. Volvé a abrir esta pantalla.',
  ) {
    super(message);
    this.name = 'TwoFactorStateChangedError';
  }
}

export interface TwoFactorLoginRepository {
  verify(code: string): Promise<TwoFactorLoginOutcome>;
  /** Descarta el login pendiente al volver al formulario de contraseña. */
  cancel(): void;
}

export interface TwoFactorSettingsRepository {
  getStatus(): Promise<TwoFactorStatus>;
  startSetup(): Promise<TwoFactorSetup>;
  /** Activa el 2FA y devuelve los códigos de recuperación, que no se vuelven a mostrar. */
  confirmSetup(code: string): Promise<string[]>;
  regenerateRecoveryCodes(password: string): Promise<string[]>;
  disable(password: string): Promise<void>;
}
