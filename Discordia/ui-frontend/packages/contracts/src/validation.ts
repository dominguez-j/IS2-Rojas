export const EMAIL_REGEX = /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/;
export const EMAIL_MAX_LENGTH = 40;

export const USERNAME_MIN_LENGTH = 2;
export const USERNAME_MAX_LENGTH = 22;
export const USERNAME_ALLOWED_CHARS_REGEX = /^[a-z0-9._]+$/;
export const USERNAME_START_REGEX = /^[a-z0-9]/;

/** Palabras reservadas que no pueden usarse como nombre de usuario. */
export const USERNAME_RESERVED_WORDS = [
  'everyone',
  'here',
  'discord',
  'discordia',
  'staff',
  'admin',
  'administrator',
  'moderator',
  'mod',
  'bot',
  'system',
  'root',
  'owner',
  'founder',
  'support',
  'help',
  'info',
  'contact',
  'api',
  'app',
  'web',
  'mail',
  'email',
  'news',
  'blog',
  'shop',
  'store',
  'buy',
  'sell',
  'pay',
  'payment',
  'billing',
  'account',
  'profile',
  'settings',
  'security',
  'privacy',
  'terms',
  'legal',
  'about',
  'status',
  'dashboard',
  'panel',
  'console',
  'dev',
  'develop',
  'development',
  'test',
  'testing',
  'staging',
  'prod',
  'production',
  'beta',
  'alpha',
  'demo',
  'preview',
  'local',
  'localhost',
  'home',
  'index',
  'main',
  'default',
  'null',
  'undefined',
  'true',
  'false',
] as const;

/** Substrings prohibidos en nombres de usuario. */
export const USERNAME_PROHIBITED_SUBSTRINGS = [
  '@',
  '#',
  ':',
  '`',
  '..',
] as const;

export const MIN_PASSWORD_LENGTH = 8;
export const MAX_PASSWORD_LENGTH = 64;

/**
 * Valida un nombre de usuario según las reglas de Discordia:
 * - Longitud: 3-22 caracteres
 * - Solo minúsculas, números, guiones bajos y puntos
 * - Debe comenzar con letra o número
 * - No puede contener dos puntos consecutivos (..)
 * - No puede contener substrings prohibidos (@, #, :, `)
 * - No puede ser una palabra reservada
 * - Se normaliza a minúsculas (case-insensitive)
 */
export function validateUsername(username: string): {
  valid: boolean;
  error?: string;
  normalized?: string;
} {
  if (!username) {
    return {valid: false, error: 'El nombre de usuario es obligatorio.'};
  }

  const normalized = username.trim().toLowerCase();

  if (normalized.length < USERNAME_MIN_LENGTH) {
    return {
      valid: false,
      error: `El nombre de usuario es demasiado corto: necesita al menos ${USERNAME_MIN_LENGTH} caracteres.`,
    };
  }

  if (normalized.length > USERNAME_MAX_LENGTH) {
    return {
      valid: false,
      error: `El nombre de usuario no puede superar los ${USERNAME_MAX_LENGTH} caracteres.`,
    };
  }

  if (!USERNAME_START_REGEX.test(normalized)) {
    return {
      valid: false,
      error: 'El nombre de usuario debe comenzar con una letra o un número.',
    };
  }

  // Verificar substrings prohibidos (incluye @, #, :, ` y ..)
  for (const prohibited of USERNAME_PROHIBITED_SUBSTRINGS) {
    if (normalized.includes(prohibited)) {
      return {
        valid: false,
        error: `El nombre de usuario contiene caracteres no permitidos: "${prohibited}".`,
      };
    }
  }

  if (!USERNAME_ALLOWED_CHARS_REGEX.test(normalized)) {
    return {
      valid: false,
      error:
        'El nombre de usuario solo puede contener letras minúsculas, números, guiones bajos (_) y puntos (.).',
    };
  }

  // Verificar palabras reservadas
  if (
    USERNAME_RESERVED_WORDS.includes(
      normalized as (typeof USERNAME_RESERVED_WORDS)[number],
    )
  ) {
    return {valid: false, error: 'Este nombre de usuario no está disponible.'};
  }

  return {valid: true, normalized};
}

export function normalizeUsername(username: string): string {
  return username.trim().toLowerCase();
}

export type EmailIssue =
  | 'required'
  | 'has-spaces'
  | 'missing-at'
  | 'missing-domain'
  | 'missing-domain-dot'
  | 'too-long'
  | 'format';

/** Devuelve el motivo puntual por el que un email no es válido, o `null` si lo es. */
export function getEmailIssue(email: string): EmailIssue | null {
  const value = email.trim();

  if (!value) {
    return 'required';
  }

  if (/\s/.test(value)) {
    return 'has-spaces';
  }

  const parts = value.split('@');

  if (parts.length === 1) {
    return 'missing-at';
  }

  if (parts.length > 2) {
    return 'format';
  }

  const [local, domain] = parts;

  if (!local || !domain) {
    return 'missing-domain';
  }

  if (!domain.includes('.') || domain.startsWith('.') || domain.endsWith('.')) {
    return 'missing-domain-dot';
  }

  if (value.length > EMAIL_MAX_LENGTH) {
    return 'too-long';
  }

  return EMAIL_REGEX.test(value) ? null : 'format';
}

export function isValidEmail(email: string): boolean {
  return getEmailIssue(email) === null;
}

export const PASSWORD_RULES = {
  length: {
    onViolation: 'La contraseña debe tener al menos 8 caracteres',
    validate: (value: string) => value.length >= 8,
  },
  lowercase: {
    onViolation: 'La contraseña debe tener al una letra minúscula',
    validate: (value: string) => /[a-z]/.test(value),
  },
  uppercase: {
    onViolation: 'La contraseña debe tener al una letra mayúscula',
    validate: (value: string) => /[A-Z]/.test(value),
  },
  number: {
    onViolation: 'La contraseña debe tener al menos un número',
    validate: (value: string) => /[0-9]/.test(value),
  },
} as const;

export const PASSWORD_REQUIREMENTS = [
  'length',
  'lowercase',
  'uppercase',
  'number',
] as const;

export type PasswordRequirement = (typeof PASSWORD_REQUIREMENTS)[number];

export type PasswordRequirementStatus = Record<PasswordRequirement, boolean>;

/**
 * Estado de cada requisito de contraseña. Permite mostrar un checklist en vivo
 * mientras la persona escribe, en vez de un único error al enviar.
 */
export function getPasswordRequirementStatus(
  password: string,
): PasswordRequirementStatus {
  return {
    length: password.length >= MIN_PASSWORD_LENGTH,
    lowercase: /[a-z]/.test(password),
    uppercase: /[A-Z]/.test(password),
    number: /[0-9]/.test(password),
  };
}

export function getMissingPasswordRequirements(
  password: string,
): PasswordRequirement[] {
  const status = getPasswordRequirementStatus(password);

  return PASSWORD_REQUIREMENTS.filter(requirement => !status[requirement]);
}

export const PIN_MIN_LENGTH = 6;
export const PIN_MAX_LENGTH = 12;
export const PIN_REGEX = /^\d+$/;

export function isValidPin(pin: string): boolean {
  return (
    pin.length >= PIN_MIN_LENGTH &&
    pin.length <= PIN_MAX_LENGTH &&
    PIN_REGEX.test(pin)
  );
}

export const TOTP_CODE_LENGTH = 6;
export const TOTP_CODE_REGEX = /^\d{6}$/;
/** Acepta el código de recuperación con o sin guion, como lo tipee el usuario. */
export const RECOVERY_CODE_REGEX = /^[a-z0-9]{4}-?[a-z0-9]{4}$/i;
