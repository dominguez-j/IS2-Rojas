import {PublicProfileCache} from './PublicProfileCache';
import {platformPublicProfileStorage} from './platformPublicProfileStorage';

/** Caché pública de miniaturas: presupuesto separado del perfil propio. */
export const publicProfileCache = new PublicProfileCache(
  platformPublicProfileStorage,
);
