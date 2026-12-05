import {
  getMissingPasswordRequirements,
  MIN_PASSWORD_LENGTH,
} from '@discordia/contracts';
import type {PasswordStrength} from '@discordia/design-system';

/** Indicador visual del formulario; no define qué acepta el backend. */
export function getPasswordStrength(password: string): PasswordStrength {
  if (!password) return 'empty';

  const missing = getMissingPasswordRequirements(password).length;
  if (missing >= 2) return 'weak';
  if (missing > 0) return 'medium';

  const hasExtraLength = password.length >= Math.max(12, MIN_PASSWORD_LENGTH);
  const hasSymbol = /[!@#$%^&*()_+\-=\[\]{};:\\|,.\/?]/.test(password);
  return hasExtraLength || hasSymbol ? 'strong' : 'acceptable';
}
