import {z} from 'zod';

/**
 * Validación de roles alineada con el contrato de server-service:
 * `CreateRoleRequest` exige nombre de 1 a 30 caracteres y color `#RRGGBB`, y
 * `UpdateRoleRequest` valida lo mismo pero solo sobre los campos que llegan.
 * El backend normaliza el color a mayúsculas, así que el cliente lo envía tal
 * cual lo escribe la persona.
 */

const HEX_COLOR = /^#[0-9a-fA-F]{6}$/;

const roleName = z
  .string()
  .trim()
  .min(1, 'El nombre del rol no puede estar vacío')
  .max(30, 'El nombre del rol no puede superar los 30 caracteres');

const roleColor = z
  .string()
  .trim()
  .regex(HEX_COLOR, 'El color debe tener el formato #RRGGBB');

export const RoleFormSchema = z.object({
  name: roleName,
  color: roleColor,
});

export type RoleForm = z.infer<typeof RoleFormSchema>;

/**
 * Edición parcial: se manda solo lo que la persona tocó, porque `PATCH` con un
 * campo vacío no es "dejarlo igual" sino "ponerlo vacío".
 */
export const EditRoleFormSchema = z.object({
  name: roleName,
  color: roleColor,
  position: z
    .string()
    .trim()
    .regex(/^\d+$/, 'La posición debe ser un número entero')
    .refine(value => Number(value) >= 0, 'La posición no puede ser negativa'),
});

export type EditRoleForm = z.infer<typeof EditRoleFormSchema>;
