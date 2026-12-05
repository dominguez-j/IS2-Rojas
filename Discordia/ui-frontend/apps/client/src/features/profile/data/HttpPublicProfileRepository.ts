import {Endpoints, type ApiClient} from '@discordia/api-client';
import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  type AvatarResponse,
  type AvatarThumbnailResponse,
  type UserProfile,
  type UserProfileResponse,
} from '@discordia/contracts';

import type {
  CachedPublicProfile,
  ProfileMetadata,
} from '../../../shared/cache/PublicProfileCacheStore';
import type {PublicProfileCache} from '../../../shared/cache/PublicProfileCache';
import type {
  CommandOutcome,
  RealtimeCommandSession,
} from '../../../shared/realtime/model/RealtimeCommand';
import {THUMBNAIL_RECONCILE_PERIOD_MS} from '../model/ThumbnailReconciliation';
import type {
  ThumbnailRefreshNotice,
  ThumbnailRefreshPort,
} from '../model/ThumbnailRefreshCommand';
import type {
  PublicProfileRepository,
  PublicProfileResources,
} from '../model/PublicProfileRepository';
import {HttpAvatarThumbnailRepository} from './HttpAvatarThumbnailRepository';
import {
  PROFILE_CONCURRENCY,
  PublicProfileCatalog,
  type PublicProfileCatalogEntry,
} from './PublicProfileCatalog';
import {mapUserProfileResponse} from './mapUserProfileResponse';

/**
 * Perfiles públicos con caché liviana de miniaturas. Las listas usan el
 * resumen (perfil + thumbnail); solo la apertura de un perfil pide además el
 * avatar completo. Las URLs firmadas nunca se persisten.
 */
export class HttpPublicProfileRepository
  implements
    PublicProfileRepository,
    PublicProfileResources,
    ThumbnailRefreshPort
{
  private readonly thumbnails: HttpAvatarThumbnailRepository;
  private readonly catalog: PublicProfileCatalog;
  private readonly summaries = new Map<string, Promise<CachedPublicProfile>>();
  private readonly revisions = new Map<string, number>();
  private readonly commits = new Map<string, Promise<unknown>>();
  private resourceSequence = 0;
  private readonly metadataRevisions = new Map<string, number>();
  private readonly thumbnailRevisions = new Map<string, number>();
  private readonly thumbnailReads = new Map<
    string,
    Promise<AvatarThumbnailResponse>
  >();
  private readonly thumbnailCheckedAt = new Map<string, number>();
  private disposed = false;
  private activeSummaryWork = 0;
  private readonly waitingSummaryWork: (() => void)[] = [];

  constructor(
    private readonly client: ApiClient,
    private readonly cache: PublicProfileCache,
  ) {
    this.thumbnails = new HttpAvatarThumbnailRepository(client);
    this.catalog = new PublicProfileCatalog(
      username => this.getCachedProfile(username),
      username => this.getProfileSummary(username),
    );
  }

  getProfileMetadata(username: string): Promise<UserProfileResponse> {
    return this.client.request<UserProfileResponse>(
      Endpoints.users.profile(username.toLowerCase()),
      {auth: true},
    );
  }

  getAvatar(username: string): Promise<AvatarResponse> {
    return this.client.request<AvatarResponse>(
      Endpoints.users.avatar(username.toLowerCase()),
      {auth: true},
    );
  }

  async refreshProfileMetadata(username: string): Promise<ProfileMetadata> {
    const key = username.toLowerCase();
    const revision = ++this.resourceSequence;
    const metadata = this.projectMetadata(
      key,
      await this.getProfileMetadata(key),
    );
    return this.serializeCommit(key, async () => {
      if (this.disposed || (this.metadataRevisions.get(key) ?? 0) > revision) {
        throw new Error('Consulta de perfil reemplazada.');
      }
      const cache = this.cache.forUser(key);
      await cache.saveMetadata(metadata);
      this.metadataRevisions.set(key, revision);
      const summary = await cache.get();
      if (summary && !this.disposed) {
        const entry = this.catalog.forUser(key);
        entry.store.pushValue(entry.project(summary));
      }
      return metadata;
    });
  }

  refreshThumbnailFor(
    username: string,
    session?: RealtimeCommandSession,
  ): Promise<CommandOutcome> {
    return this.withSummarySlot(() =>
      this.loadRefreshedThumbnail(username.toLowerCase(), session),
    );
  }

  async reconcileThumbnailFor(
    username: string,
    session?: RealtimeCommandSession,
    initial = false,
  ): Promise<CommandOutcome> {
    const key = username.toLowerCase();
    // La lista y el timer pueden interesarse por el mismo perfil.
    const checkedAt = this.thumbnailCheckedAt.get(key);
    await this.summaries.get(key)?.catch(() => undefined);
    if (this.disposed || (session && !session.isActive()))
      return {status: 'cancelled'};
    if (
      this.thumbnailCheckedAt.get(key) !== checkedAt ||
      (initial && this.isThumbnailFresh(key))
    )
      return {status: 'success'};
    return this.refreshThumbnailFor(key, session);
  }

  private isThumbnailFresh(username: string): boolean {
    const lastCheckedAt = this.thumbnailCheckedAt.get(username);
    return (
      lastCheckedAt !== undefined &&
      Date.now() - lastCheckedAt < THUMBNAIL_RECONCILE_PERIOD_MS
    );
  }

  private readThumbnail(username: string): Promise<AvatarThumbnailResponse> {
    const pending = this.thumbnailReads.get(username);
    if (pending) return pending;
    const request = this.thumbnails.get(username).finally(() => {
      this.thumbnailReads.delete(username);
    });
    this.thumbnailReads.set(username, request);
    return request;
  }

  getCachedProfile(username: string): Promise<CachedPublicProfile | null> {
    return this.cache
      .forUser(username)
      .get()
      .catch(() => null);
  }

  summaryFor(username: string): PublicProfileCatalogEntry {
    return this.catalog.forUser(username);
  }

  async refreshSummary(username: string): Promise<void> {
    await this.catalog.refresh(username);
  }

  refreshSummaries(usernames: string[]): Promise<void> {
    return this.catalog.refreshMany(usernames);
  }

  ensureSummaries(usernames: string[]): Promise<void> {
    return this.catalog.ensureMany(usernames);
  }

  getProfileSummary(username: string): Promise<CachedPublicProfile> {
    const normalized = username.toLowerCase();
    const pending = this.summaries.get(normalized);
    if (pending) return pending;
    const request = this.withSummarySlot(() =>
      this.loadSummary(normalized),
    ).finally(() => {
      if (this.summaries.get(normalized) === request)
        this.summaries.delete(normalized);
    });
    this.summaries.set(normalized, request);
    return request;
  }

  private async loadSummary(normalized: string): Promise<CachedPublicProfile> {
    if (this.disposed) throw new Error('Repositorio de perfiles cerrado.');
    const revision = this.nextRevision(normalized);
    const resourceRevision = ++this.resourceSequence;
    const cached = await this.getCachedProfile(normalized);

    let profile: UserProfileResponse;
    let thumbnail: AvatarThumbnailResponse | null;
    try {
      [profile, thumbnail] = await Promise.all([
        this.getProfileMetadata(normalized),
        cached && this.isThumbnailFresh(normalized)
          ? Promise.resolve(null)
          : this.readThumbnail(normalized).catch(() => null),
      ]);
    } catch (error) {
      if (cached) return (await this.getCachedProfile(normalized)) ?? cached;
      throw error;
    }

    const summary = await this.persistSummary(
      normalized,
      profile,
      thumbnail,
      null,
      cached,
      revision,
      resourceRevision,
    );
    if (
      thumbnail &&
      (!thumbnail.url || summary.thumbnailUri !== thumbnail.url) &&
      !this.disposed
    )
      this.thumbnailCheckedAt.set(normalized, Date.now());
    return summary;
  }

  async getProfile(username: string): Promise<UserProfile> {
    const normalized = username.toLowerCase();
    if (this.disposed) throw new Error('Repositorio de perfiles cerrado.');
    const revision = this.nextRevision(normalized);
    const resourceRevision = ++this.resourceSequence;
    const cached = await this.getCachedProfile(normalized);
    const [profile, thumbnail, avatar] = await Promise.all([
      this.getProfileMetadata(normalized),
      this.readThumbnail(normalized).catch(() => null),
      this.getAvatar(normalized).catch(() => null),
    ]);
    const summary = await this.persistSummary(
      normalized,
      profile,
      thumbnail,
      avatar,
      cached,
      revision,
      resourceRevision,
    );
    return {
      ...mapUserProfileResponse(profile),
      alias: summary.alias,
      description: summary.description,
      state: summary.state,
      statusText: summary.statusText,
      photo: avatar ? (avatar.url ?? '') : (summary.thumbnailUri ?? ''),
      fallbackColor: avatar?.fallbackColor ?? summary.fallbackColor,
      avatarUploadId: avatar ? avatar.uploadId : summary.avatarUploadId,
      avatarCrop: avatar ? (avatar.crop ?? null) : summary.avatarCrop,
    };
  }

  refreshThumbnail(
    notice: ThumbnailRefreshNotice,
    session: RealtimeCommandSession,
  ): Promise<CommandOutcome> {
    return this.withSummarySlot(() =>
      this.loadRefreshedThumbnail(notice.username, session, true),
    );
  }

  private async withSummarySlot<T>(operation: () => Promise<T>): Promise<T> {
    if (this.activeSummaryWork < PROFILE_CONCURRENCY) {
      this.activeSummaryWork += 1;
    } else {
      await new Promise<void>(resolve => this.waitingSummaryWork.push(resolve));
    }

    try {
      return await operation();
    } finally {
      const next = this.waitingSummaryWork.shift();
      if (next) next();
      else this.activeSummaryWork -= 1;
    }
  }

  private async loadRefreshedThumbnail(
    username: string,
    session?: RealtimeCommandSession,
    fromNotice = false,
  ): Promise<CommandOutcome> {
    const isCurrent = () => !this.disposed && (session?.isActive() ?? true);
    if (!isCurrent()) return {status: 'cancelled'};

    const revision = ++this.resourceSequence;
    // Un aviso puede llegar durante una lectura iniciada antes del cambio.
    const thumbnail = fromNotice
      ? await this.thumbnails.get(username)
      : await this.readThumbnail(username);
    if (!isCurrent()) return {status: 'cancelled'};
    const blob =
      thumbnail.url && thumbnail.uploadId
        ? await this.thumbnails.download(thumbnail.url, session?.signal)
        : null;

    return this.serializeCommit(username, async () => {
      if (
        !isCurrent() ||
        (this.thumbnailRevisions.get(username) ?? 0) > revision
      ) {
        return {status: 'cancelled'};
      }
      const saved = await this.cache.forUser(username).saveRefreshedThumbnail(
        {
          avatarUploadId: thumbnail.uploadId,
          avatarCrop: thumbnail.crop ?? null,
          fallbackColor: thumbnail.fallbackColor,
        },
        blob,
        isCurrent,
      );
      if (!saved || !isCurrent()) return {status: 'cancelled'};

      this.thumbnailRevisions.set(username, revision);
      const publish = () =>
        this.catalog.forUser(username).publishThumbnail(saved);
      if (session && !session.commit(publish)) return {status: 'cancelled'};
      if (!session) publish();
      this.thumbnailCheckedAt.set(username, Date.now());
      return {status: 'success'};
    });
  }

  dispose(): void {
    this.disposed = true;
    this.catalog.dispose();
    this.revisions.clear();
    this.metadataRevisions.clear();
    this.thumbnailRevisions.clear();
    this.thumbnailReads.clear();
    this.thumbnailCheckedAt.clear();
  }

  private nextRevision(username: string): number {
    const revision = (this.revisions.get(username) ?? 0) + 1;
    this.revisions.set(username, revision);
    return revision;
  }

  private persistSummary(
    username: string,
    profile: UserProfileResponse,
    thumbnail: AvatarThumbnailResponse | null,
    avatar: AvatarResponse | null,
    cached: CachedPublicProfile | null,
    revision: number,
    resourceRevision: number,
  ): Promise<CachedPublicProfile> {
    return this.serializeCommit(username, async () => {
      if (this.revisions.get(username) !== revision) {
        const latest = await this.getCachedProfile(username);
        if (latest) return latest;
        throw new Error('Consulta de perfil reemplazada.');
      }
      const preserveThumbnail =
        (this.thumbnailRevisions.get(username) ?? 0) > resourceRevision ||
        (!thumbnail &&
          (await this.cache
            .forUser(username)
            .hasRefreshedThumbnail()
            .catch(() => false)));
      const summary = await this.persistSummaryNow(
        username,
        profile,
        thumbnail,
        avatar,
        cached,
        preserveThumbnail,
        resourceRevision,
      );
      const entry = this.catalog.forUser(username);
      if (!preserveThumbnail && !this.disposed && entry.thumbnail.peek()) {
        const {avatarUploadId, avatarCrop, fallbackColor, thumbnailUri} =
          summary;
        entry.publishThumbnail({
          avatarUploadId,
          avatarCrop,
          fallbackColor,
          thumbnailUri,
        });
      }
      return entry.project(summary);
    });
  }

  private serializeCommit<T>(
    username: string,
    operation: () => Promise<T>,
  ): Promise<T> {
    const previous = this.commits.get(username) ?? Promise.resolve();
    const commit = previous
      .catch(() => undefined)
      .then(operation)
      .finally(() => {
        if (this.commits.get(username) === commit)
          this.commits.delete(username);
      });
    this.commits.set(username, commit);
    return commit;
  }

  private projectMetadata(
    username: string,
    profile: UserProfileResponse,
  ): ProfileMetadata {
    const mapped = mapUserProfileResponse(profile);
    const {profileId, alias, description, state, statusText, createdAt} =
      mapped;
    return {
      username,
      profileId,
      alias,
      description,
      state,
      statusText,
      createdAt,
    };
  }

  private async persistSummaryNow(
    username: string,
    profile: UserProfileResponse,
    thumbnail: AvatarThumbnailResponse | null,
    avatar: AvatarResponse | null,
    cached: CachedPublicProfile | null,
    preserveThumbnail: boolean,
    resourceRevision: number,
  ): Promise<CachedPublicProfile> {
    cached = (await this.getCachedProfile(username)) ?? cached;
    const metadataIsCurrent =
      (this.metadataRevisions.get(username) ?? 0) <= resourceRevision;
    const metadata =
      metadataIsCurrent || !cached
        ? this.projectMetadata(username, profile)
        : {
            username,
            profileId: cached.profileId,
            alias: cached.alias,
            description: cached.description,
            state: cached.state,
            statusText: cached.statusText,
            createdAt: cached.createdAt,
          };
    const fallbackColor =
      thumbnail?.fallbackColor ??
      avatar?.fallbackColor ??
      cached?.fallbackColor ??
      DEFAULT_AVATAR_FALLBACK_COLOR;
    // La apertura completa puede observar un avatar más nuevo que la consulta TN.
    // Una respuesta explícita sin avatar también invalida la miniatura anterior.
    const identity = avatar ?? thumbnail;
    const avatarUploadId = identity
      ? identity.uploadId
      : (cached?.avatarUploadId ?? null);
    const usableThumbnail =
      thumbnail?.uploadId === avatarUploadId ? thumbnail : null;
    const presentationSource = usableThumbnail ?? identity;
    const avatarCrop = presentationSource
      ? (presentationSource.crop ?? null)
      : (cached?.avatarCrop ?? null);
    // Si el avatar cambió, la miniatura anterior ya no representa al usuario.
    // No se reutiliza aunque falle la descarga de la nueva.
    const previousUploadId = cached?.avatarUploadId ?? null;
    const thumbnailChanged = avatarUploadId !== previousUploadId;
    const summary: CachedPublicProfile = {
      ...metadata,
      fallbackColor,
      avatarUploadId,
      avatarCrop,
      thumbnailUri: thumbnailChanged ? null : (cached?.thumbnailUri ?? null),
    };

    const cache = this.cache.forUser(username);
    if (metadataIsCurrent) {
      await cache
        .saveMetadata(metadata)
        .then(() => {
          this.metadataRevisions.set(username, resourceRevision);
        })
        .catch(() => undefined);
    }
    if (preserveThumbnail) {
      const latest = await cache.getThumbnail().catch(() => null);
      return latest ? {...summary, ...latest} : summary;
    }

    // Las aperturas conjuntas comprueban que los dos endpoints observaron la misma carga.
    const presentation = {avatarUploadId, avatarCrop, fallbackColor};
    if (usableThumbnail || avatar)
      this.thumbnailRevisions.set(username, resourceRevision);
    if (usableThumbnail?.url && usableThumbnail.uploadId) {
      if (summary.thumbnailUri) {
        await cache
          .updateThumbnailPresentation(presentation)
          .catch(() => undefined);
        return summary;
      }
      const blob = await this.thumbnails
        .download(usableThumbnail.url)
        .catch(() => null);
      if (blob) {
        const saved = await cache
          .saveRefreshedThumbnail(presentation, blob, () => !this.disposed)
          .catch(() => null);
        if (saved) return {...summary, ...saved};
      }
      await cache
        .saveRefreshedThumbnail(presentation, null, () => !this.disposed)
        .catch(() => null);
      return {...summary, thumbnailUri: usableThumbnail.url};
    }
    if (usableThumbnail || avatar) {
      await cache
        .saveRefreshedThumbnail(presentation, null, () => !this.disposed)
        .catch(() => null);
      return {...summary, thumbnailUri: null};
    }
    return summary;
  }
}
