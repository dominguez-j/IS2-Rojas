import type {ReadonlySignal} from '@preact/signals-react';
import type {
  AvatarResponse,
  UserProfile,
  UserProfileResponse,
} from '@discordia/contracts';

import type {
  CachedPublicProfile,
  CachedThumbnail,
  ProfileMetadata,
} from '../../../shared/cache/PublicProfileCacheStore';
import type {CommandOutcome} from '../../../shared/realtime/model/RealtimeCommand';
import type {Store} from '../../../shared/repository/store';
import type {RefreshOutcome} from '../../../shared/repository/repository';

/**
 * Datos livianos de un perfil público para superficies minimizadas. La
 * miniatura sale de la caché local; nunca de una URL firmada persistida.
 */
export type PublicProfileSummary = CachedPublicProfile;

export type PublicProfileSummaryStore = Store<CachedPublicProfile, unknown>;

/** Contrato de una entrada observable; el modelo no depende del adaptador HTTP. */
export interface PublicProfileSummaryEntry {
  readonly store: PublicProfileSummaryStore;
  readonly thumbnail?: ReadonlySignal<CachedThumbnail | null>;
  refresh(): Promise<RefreshOutcome<CachedPublicProfile, unknown>>;
  dispose(): void;
}

/**
 * Lectura de perfiles públicos. El catálogo de resúmenes pertenece a la
 * instancia del provider: no hay un mapa global username → store.
 */
export interface PublicProfileResources {
  getProfileMetadata(username: string): Promise<UserProfileResponse>;
  refreshProfileMetadata(username: string): Promise<ProfileMetadata>;
  getAvatar(username: string): Promise<AvatarResponse>;
  refreshThumbnailFor(username: string): Promise<CommandOutcome>;
}

export interface PublicProfileRepository {
  /** Copia local sin red; es el fallback inmediato de listas y aperturas. */
  getCachedProfile(username: string): Promise<CachedPublicProfile | null>;
  /** Entrada reactiva del catálogo para un username. */
  summaryFor(username: string): PublicProfileSummaryEntry;
  /** Caché primero, consulta liviana después. */
  refreshSummary(username: string): Promise<void>;
  /** Refresca varios resúmenes con concurrencia acotada. */
  refreshSummaries(usernames: string[]): Promise<void>;
  /** Solicita los resúmenes aún no pedidos en esta sesión; comparte consultas en curso. */
  ensureSummaries(usernames: string[]): Promise<void>;
  /** Perfil liviano + miniatura, para listas. Actualiza la caché. */
  getProfileSummary(username: string): Promise<PublicProfileSummary>;
  /**
   * Apertura de perfil: consulta el perfil y el avatar completo. La caché
   * liviana queda disponible como fallback mientras llega la respuesta.
   */
  getProfile(username: string): Promise<UserProfile>;
  dispose(): void;
}
