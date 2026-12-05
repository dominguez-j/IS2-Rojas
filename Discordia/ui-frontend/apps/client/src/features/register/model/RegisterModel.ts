import {
  EMAIL_MAX_LENGTH,
  MAX_PASSWORD_LENGTH,
  PASSWORD_RULES,
  isValidEmail,
  validateUsername,
} from '@discordia/contracts';
import {z} from 'zod';

export type RegisterCredentials = {
  username: string;
  email: string;
  password: string;
};

const PasswordSchema = Object.values(PASSWORD_RULES)
  .reduce(
    (schema, rule) =>
      schema.refine(rule.validate, {
        message: rule.onViolation,
      }),
    z.string(),
  )
  .max(
    MAX_PASSWORD_LENGTH,
    `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
  );

export const RegisterFormSchema = z
  .object({
    username: z
      .string()
      .trim()
      .transform(value => value.toLowerCase())
      .superRefine((value, ctx) => {
        const result = validateUsername(value);
        if (!result.valid) {
          ctx.addIssue({
            code: z.ZodIssueCode.custom,
            message: result.error || 'Nombre de usuario inválido.',
          });
        }
      }),
    email: z
      .string()
      .trim()
      .min(1, 'Ingresá tu correo electrónico.')
      .max(
        EMAIL_MAX_LENGTH,
        `El correo no puede superar los ${EMAIL_MAX_LENGTH} caracteres.`,
      )
      .refine(isValidEmail, 'El email no tiene un formato válido'),
    password: PasswordSchema,
    confirmPassword: z
      .string()
      .min(1, 'La contraseña debe confirmarse')
      .max(
        MAX_PASSWORD_LENGTH,
        `La contraseña no puede superar los ${MAX_PASSWORD_LENGTH} caracteres.`,
      ),
  })
  .refine(form => form.password === form.confirmPassword, {
    message: 'Las contraseñas no coinciden.',
    path: ['confirmPassword'],
  });

export type RegisterForm = z.infer<typeof RegisterFormSchema>;
