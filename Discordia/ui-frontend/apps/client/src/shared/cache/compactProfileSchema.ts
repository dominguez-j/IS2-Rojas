import {z} from 'zod';
import {isValidAvatarCrop} from '@discordia/contracts';

/** Valida los datos persistidos antes de construir un perfil de dominio. */
export const compactProfileSchema = z.object({
  username: z.string().min(1),
  alias: z.string(),
  description: z.string().max(2000).default(''),
  state: z.enum(['online', 'idle', 'hidden', 'do-not-disturb']),
  fallbackColor: z.string().regex(/^#[0-9a-fA-F]{6}$/),
  photo: z.string().nullable(),
  avatarCrop: z
    .object({
      width: z.number().int().min(1).max(100000),
      height: z.number().int().min(1).max(100000),
      centerX: z.number().int().min(0).max(10000),
      centerY: z.number().int().min(0).max(10000),
      radius: z.number().int().min(1).max(10000),
    })
    .refine(isValidAvatarCrop)
    .nullable()
    .optional(),
});
