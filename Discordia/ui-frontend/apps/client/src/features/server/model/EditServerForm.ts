import {z} from 'zod';

import type {ServerIconChange} from '../../serverIcons/model/ServerIconModel';

export const EditServerFormSchema = z.object({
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

export type EditServerForm = z.infer<typeof EditServerFormSchema>;

/** Payload que envía la pantalla de edición del servidor (nombre, descripción, rol e ícono). */
export type EditServerInput = {
  name: string;
  description: string;
  defaultRoleId?: number | null;
  /** Cambio pendiente del ícono; ausente si no se tocó. */
  iconChange?: ServerIconChange;
};
