import {ProfileCache} from './ProfileCache';
import {platformSessionStorage} from './platformSessionStorage';

/** Única política de presupuesto para las cachés de UI por cuenta. */
export const profileCache = new ProfileCache(platformSessionStorage);
