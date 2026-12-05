import {z} from 'zod';
import {MAX_PASSWORD_LENGTH, MIN_PASSWORD_LENGTH} from '@discordia/contracts';

export type RecoverPasswordCredentials = {
  token: string;
  newPassword: string;
};

export const RecoverPasswordSchema = z
  .object({
    token: z.string().trim().min(1, 'El token es obligatorio.'),
    newPassword: z
      .string()
      .trim()
      .min(
        MIN_PASSWORD_LENGTH,
        `La contraseña debe tener al menos ${MIN_PASSWORD_LENGTH} caracteres.`,
      )
      .max(
        MAX_PASSWORD_LENGTH,
        `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
      ),
    confirmNewPassword: z
      .string()
      .trim()
      .min(1, 'Confirmá tu nueva contraseña.')
      .max(
        MAX_PASSWORD_LENGTH,
        `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
      ),
  })
  .refine(form => form.newPassword === form.confirmNewPassword, {
    message: 'Las contraseñas no coinciden.',
    path: ['confirmNewPassword'],
  });

export type RecoverPasswordModel = z.infer<typeof RecoverPasswordSchema>;
