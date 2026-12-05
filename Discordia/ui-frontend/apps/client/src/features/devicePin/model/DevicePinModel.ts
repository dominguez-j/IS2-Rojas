import {z} from 'zod';
import {PIN_MAX_LENGTH, PIN_MIN_LENGTH, PIN_REGEX} from '@discordia/contracts';

const pinField = z
  .string()
  .min(1, 'Ingresá tu PIN.')
  .regex(PIN_REGEX, 'El PIN solo puede tener números.')
  .min(PIN_MIN_LENGTH, `El PIN debe tener al menos ${PIN_MIN_LENGTH} dígitos.`)
  .max(
    PIN_MAX_LENGTH,
    `El PIN no puede superar los ${PIN_MAX_LENGTH} dígitos.`,
  );

export const PinLoginSchema = z.object({pin: pinField});

export const PinSetupSchema = z
  .object({
    pin: pinField,
    confirmPin: z.string().min(1, 'Repetí el PIN.'),
    password: z.string().min(1, 'Ingresá tu contraseña.'),
    // Lo exige el view model solo cuando user-service avisa que la cuenta tiene 2FA.
    twoFactorCode: z.string(),
  })
  .refine(data => data.pin === data.confirmPin, {
    message: 'Los PIN no coinciden.',
    path: ['confirmPin'],
  });

export type PinLoginModel = z.infer<typeof PinLoginSchema>;
export type PinSetupModel = z.infer<typeof PinSetupSchema>;

export class InvalidPinError extends Error {
  constructor(message = 'El PIN es incorrecto.') {
    super(message);
    this.name = 'InvalidPinError';
  }
}

export class PinBlockedError extends Error {
  constructor(
    message = 'Superaste los intentos permitidos. Ingresá con tu email y contraseña o probá de nuevo en unos minutos.',
  ) {
    super(message);
    this.name = 'PinBlockedError';
  }
}

export interface PinLoginRepository {
  loginWithPin(pin: string): Promise<void>;
}

/** La cuenta tiene 2FA: hay que volver a enviar el pedido con el código. */
export class TwoFactorCodeRequiredError extends Error {
  constructor() {
    super('Ingresá el código de tu app de autenticación.');
    this.name = 'TwoFactorCodeRequiredError';
  }
}

export class PinWrongPasswordError extends Error {
  constructor() {
    super('La contraseña es incorrecta.');
    this.name = 'PinWrongPasswordError';
  }
}

export class PinInvalidTwoFactorCodeError extends Error {
  constructor() {
    super('El código es incorrecto o ya se usó.');
    this.name = 'PinInvalidTwoFactorCodeError';
  }
}

/** Las cuentas que entran con Google no tienen contraseña con la que confirmar el PIN. */
export class PinRequiresPasswordError extends Error {
  constructor() {
    super(
      'Tu cuenta ingresa con Google y no tiene contraseña, así que no puede usar PIN.',
    );
    this.name = 'PinRequiresPasswordError';
  }
}

export type PinSetupInput = {
  pin: string;
  password: string;
  twoFactorCode?: string;
};

export interface PinSetupRepository {
  configurePin(input: PinSetupInput): Promise<void>;
}
