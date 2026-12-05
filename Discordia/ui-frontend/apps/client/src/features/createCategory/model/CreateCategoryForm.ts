import {z} from 'zod';

export const CreateCategoryFormSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'El nombre de la categoría no puede estar vacío')
    .max(30, 'El nombre de la categoría no puede superar los 30 caracteres'),
});

export type CreateCategoryForm = z.infer<typeof CreateCategoryFormSchema>;
