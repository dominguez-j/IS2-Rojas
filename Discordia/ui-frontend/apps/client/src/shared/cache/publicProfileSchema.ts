import {z} from 'zod';
import {isValidAvatarCrop} from '@discordia/contracts';

/** Valida los metadatos persistidos antes de exponerlos a la UI. */
export const avatarCropSchema = z.object({
  width: z.number().int().min(1).max(100000),
  height: z.number().int().min(1).max(100000),
  centerX: z.number().int().min(0).max(10000),
  centerY: z.number().int().min(0).max(10000),
  radius: z.number().int().min(1).max(10000),
});

export const publicProfileMetadataSchema = z.object({
  username: z.string().min(1),
  profileId: z.string().min(1),
  alias: z.string(),
  description: z.string().max(2000).default(''),
  state: z.enum(['online', 'idle', 'hidden', 'do-not-disturb']),
  statusText: z.string().max(64).default(''),
  createdAt: z.string(),
  fallbackColor: z.string().regex(/^#[0-9a-fA-F]{6}$/),
  avatarUploadId: z.string().min(1).nullable().default(null),
  avatarCrop: avatarCropSchema
    .refine(isValidAvatarCrop)
    .nullable()
    .default(null),
});
