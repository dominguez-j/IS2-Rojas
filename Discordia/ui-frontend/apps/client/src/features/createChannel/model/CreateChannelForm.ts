import {z} from 'zod';

export const CreateChannelFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'El nombre del canal no puede estar vacío')
    .max(30, 'El nombre del canal no puede superar los 30 caracteres'),
  type: z.enum(['TEXT', 'VOICE']),
  categoryId: z.string().optional(),
  topic: z
    .string()
    .max(30, 'El tema no puede superar los 30 caracteres')
    .optional(),
});

export type CreateChannelForm = z.infer<typeof CreateChannelFormSchema>;
