import {z} from 'zod';
import {EMAIL_MAX_LENGTH, isValidEmail} from '@discordia/contracts';

export type ForgotPasswordCredentials = {
  email: string;
};

export const ForgotPasswordSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'Ingresá tu correo electrónico.')
    .max(
      EMAIL_MAX_LENGTH,
      `El correo no puede superar los ${EMAIL_MAX_LENGTH} caracteres.`,
    )
    .refine(isValidEmail, 'El email no tiene un formato válido'),
});

export type ForgotPasswordModel = z.infer<typeof ForgotPasswordSchema>;
