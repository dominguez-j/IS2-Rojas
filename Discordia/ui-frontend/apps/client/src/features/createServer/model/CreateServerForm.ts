import {z} from 'zod';

export const CreateServerFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'El nombre del servidor no puede estar vacío')
    .max(100, 'El nombre del servidor no puede superar los 100 caracteres'),

  description: z
    .string()
    .max(
      1024,
      'La descripción del servidor no puede superar los 1024 caracteres',
    )
    .optional(),
});

export type CreateServerForm = z.infer<typeof CreateServerFormSchema>;
