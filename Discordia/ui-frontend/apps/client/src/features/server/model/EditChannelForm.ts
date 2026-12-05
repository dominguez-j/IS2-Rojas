import {z} from 'zod';

export const EditChannelFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'El nombre del canal no puede estar vacío')
    .max(100, 'El nombre del canal no puede superar los 100 caracteres'),
  topic: z
    .string()
    .max(1024, 'El tema del canal no puede superar los 1024 caracteres')
    .optional(),
});

export type EditChannelForm = z.infer<typeof EditChannelFormSchema>;
