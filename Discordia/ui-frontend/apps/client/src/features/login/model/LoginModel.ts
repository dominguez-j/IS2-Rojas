import {z} from 'zod';
import {
  EMAIL_MAX_LENGTH,
  MAX_PASSWORD_LENGTH,
  USERNAME_MAX_LENGTH,
  isValidEmail,
  validateUsername,
} from '@discordia/contracts';

export type LoginCredentials = {
  identifier: string;
  password: string;
};

export const LoginSchema = z.object({
  identifier: z
    .string()
    .trim()
    .min(1, 'Ingresá tu correo o nombre de usuario.')
    .max(
      Math.max(EMAIL_MAX_LENGTH, USERNAME_MAX_LENGTH),
      'El identificador es demasiado largo.',
    )
    .refine(value => {
      const trimmed = value.trim();
      if (isValidEmail(trimmed)) {
        return true;
      }
      const result = validateUsername(trimmed);
      return result.valid;
    }, 'Ingresá un email o nombre de usuario válido.'),
  password: z
    .string()
    .min(1, 'Ingresá tu contraseña.')
    .max(
      MAX_PASSWORD_LENGTH,
      `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
    ),
});

export type LoginModel = z.infer<typeof LoginSchema>;
