import {signal} from '@preact/signals-react';
import type {ApiClient} from '@discordia/api-client';
import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  isValidAvatarCrop,
  type AvatarAttemptResponse,
  type AvatarResponse,
  type AvatarUploadResponse,
  type UpdateUserProfileRequest,
  type UserProfile,
  type UserProfileResponse,
} from '@discordia/contracts';
import {
  avatarContentType,
  isSupportedAvatarDimensions,
  isSupportedAvatarSize,
  type AvatarSelectionValidator,
  type OwnAvatarPresentation,
  type PickedAvatarImage,
  type UserProfileRepository,
  type UserProfileSnapshot,
} from '@discordia/design-system';
import {ApiError, Endpoints} from '@discordia/api-client';
import {
  catchError,
  concat,
  defer,
  EMPTY,
  map,
  mergeMap,
  of,
  type ObservableInput,
} from 'rxjs';

import {mapUserProfileResponse} from './mapUserProfileResponse';
import {inspectAvatarBytes} from '../model/AvatarImageValidation';
import {blobBytes} from '../../../shared/cache/blobBytes';
import type {AvatarAttemptSnapshot} from '../../../shared/cache/CacheStore';
import type {ProfileCacheAccess} from '../../../shared/cache/UserProfileCache';
import type {Consumer} from '../../../shared/repository/consumers';
import {switchStrategy} from '../../../shared/repository/flatteners';
import {identityMapper} from '../../../shared/repository/mappers';
import {
  RepositoryImpl,
  type RefreshOutcome,
} from '../../../shared/repository/repository';
import {Store} from '../../../shared/repository/store';

/**
 * Publica primero la copia local (si existe) para que la vista no quede vacía
 * y después el perfil confirmado por el backend. `getUserProfile` conserva la
 * lógica de avatar y caché que ya existía.
 */
const AVATAR_RECHECK_MS = 3 * 60 * 60 * 1000;

class OwnProfileConsumer implements Consumer<void, UserProfileSnapshot> {
  constructor(
    private readonly cache: ProfileCacheAccess,
    private readonly loadRemote: () => Promise<UserProfile>,
  ) {}

  consume(): ObservableInput<UserProfileSnapshot> {
    const cached$ = defer(() => this.cache.get()).pipe(
      catchError(() => of(null)),
      mergeMap(profile =>
        profile ? of<UserProfileSnapshot>({source: 'cache', profile}) : EMPTY,
      ),
    );

    const remote$ = defer(() => this.loadRemote()).pipe(
      map((profile): UserProfileSnapshot => ({source: 'remote', profile})),
    );

    return concat(cached$, remote$);
  }
}

/**
 * Perfil propio vía `GET/PATCH /users/profiles/{username}` (gateway →
 * user-service). El username se normaliza a minúsculas porque así lo exige
 * el backend.
 */
export class HttpUserProfileRepository implements UserProfileRepository {
  readonly profileStore: Store<UserProfileSnapshot, unknown>;
  readonly avatarPresentation = signal<OwnAvatarPresentation | null>(null);
  private avatarAttempt: AvatarAttemptSnapshot | null = null;
  private confirmedAvatarUploadId: string | null = null;
  private avatarHydration?: Promise<void>;
  private avatarCheck?: {uploadId: string; promise: Promise<void>};
  private avatarTimer?: ReturnType<typeof setTimeout>;
  private avatarRefreshAt = Date.now() + AVATAR_RECHECK_MS;
  private trackingActive = false;
  private disposed = false;
  private avatarRevision = 0;
  private uploadSequence = 0;
  private previewObjectUrl?: string;
  private readonly inspectedAvatars = new WeakMap<
    Blob,
    PickedAvatarImage['mimeType']
  >();
  private readonly profileRepository: RepositoryImpl<
    void,
    UserProfileSnapshot,
    unknown
  >;
  private readonly client: ApiClient;
  private readonly username: string;
  private readonly cache: ProfileCacheAccess;

  constructor(
    client: ApiClient,
    username: string,
    cache: ProfileCacheAccess,
    private readonly refreshOwnThumbnail?: () => Promise<unknown>,
  ) {
    this.client = client;
    this.username = username.toLowerCase();
    this.cache = cache;
    this.profileStore = new Store<UserProfileSnapshot, unknown>();
    this.profileRepository = new RepositoryImpl(this.profileStore, {
      inputMapper: identityMapper<void>(),
      outputMapper: identityMapper<UserProfileSnapshot>(),
      errorMapper: identityMapper<unknown>(),
      consumer: new OwnProfileConsumer(this.cache, () => this.getUserProfile()),
      flattener: switchStrategy,
    });
  }

  getCompactProfile() {
    return this.cache.get();
  }

  refreshProfile(): Promise<RefreshOutcome<UserProfileSnapshot, unknown>> {
    return this.profileRepository.refresh(undefined);
  }

  clearProfileError(): void {
    this.profileRepository.clearError();
  }

  dispose(): void {
    this.disposed = true;
    this.avatarRevision++;
    this.stopAvatarTimer();
    this.releasePreviewObjectUrl();
    this.profileRepository.dispose();
  }

  private releasePreviewObjectUrl(): void {
    const uri = this.previewObjectUrl;
    this.previewObjectUrl = undefined;
    if (uri && typeof URL.revokeObjectURL === 'function') {
      URL.revokeObjectURL(uri);
    }
  }

  setAvatarTrackingActive(active: boolean): void {
    this.trackingActive = active;
    this.scheduleAvatarCheck();
  }

  hasPendingAvatar(): boolean {
    return this.avatarAttempt !== null;
  }

  private hydrateAvatarAttempt(): Promise<void> {
    this.avatarHydration ??= this.restoreAvatarAttempt();
    return this.avatarHydration;
  }

  private async restoreAvatarAttempt(): Promise<void> {
    const revision = this.avatarRevision;
    const stored = await this.cache.readAvatarAttempt?.().catch(() => null);
    if (!stored || !this.isCurrentAvatar(revision)) return;
    this.avatarAttempt = stored.attempt;
    this.confirmedAvatarUploadId = stored.attempt.confirmedUploadId;
    if (stored.attempt.visible) {
      this.avatarPresentation.value = {
        uploadId: stored.attempt.uploadId,
        uri: stored.uri,
        crop: stored.attempt.crop,
        pending: true,
      };
    }
    this.scheduleAvatarCheck();
  }

  private isCurrentAvatar(revision: number): boolean {
    return !this.disposed && revision === this.avatarRevision;
  }

  private stopAvatarTimer(): void {
    if (this.avatarTimer !== undefined) clearTimeout(this.avatarTimer);
    this.avatarTimer = undefined;
  }

  private scheduleAvatarCheck(): void {
    this.stopAvatarTimer();
    if (!this.trackingActive || this.disposed) return;
    const attempt = this.avatarAttempt;
    if (attempt && this.avatarCheck?.uploadId === attempt.uploadId) return;
    const dueAt = attempt?.nextCheckAt ?? this.avatarRefreshAt;
    this.avatarTimer = setTimeout(
      () => {
        if (this.avatarAttempt) {
          void this.reconcileAvatarAttempt();
        } else {
          void this.refreshAvatarOnSchedule();
        }
      },
      Math.max(0, dueAt - Date.now()),
    );
  }

  private async refreshAvatarOnSchedule(): Promise<void> {
    if (this.disposed || !this.trackingActive) return;
    this.avatarRefreshAt = Date.now() + AVATAR_RECHECK_MS;
    await this.refreshConfirmedAvatar(this.avatarRevision);
    this.scheduleAvatarCheck();
  }

  private async refreshConfirmedAvatar(revision: number): Promise<void> {
    try {
      const avatar = await this.getAvatar();
      if (!this.isCurrentAvatar(revision) || this.avatarAttempt) return;
      const current = this.avatarPresentation.peek();
      let uri: string | null = null;
      if (avatar.uploadId && avatar.url) {
        if (current?.uploadId === avatar.uploadId && current.uri) {
          // El candidato aprobado tiene los mismos bytes que se enviaron al PUT.
          uri = current.uri;
        } else {
          const response = await fetch(avatar.url);
          if (!response.ok) return;
          const blob = await response.blob();
          if (
            !isSupportedAvatarSize(blob.size) ||
            !this.isCurrentAvatar(revision)
          )
            return;
          uri =
            (await this.cache.saveAvatar(blob).catch(() => null)) ?? avatar.url;
        }
      } else if (avatar.uploadId === null) {
        await this.cache.removeAvatar().catch(() => undefined);
      }
      if (!this.isCurrentAvatar(revision)) return;
      this.confirmedAvatarUploadId = avatar.uploadId;
      this.avatarPresentation.value = {
        uploadId: avatar.uploadId,
        uri,
        crop: avatar.crop ?? null,
        pending: false,
      };
      if (uri !== this.previewObjectUrl) this.releasePreviewObjectUrl();
      const cached = await this.cache.get().catch(() => null);
      if (cached && this.isCurrentAvatar(revision)) {
        const {photo: _photo, ...metadata} = cached;
        await this.cache
          .saveProfile({
            ...metadata,
            avatarCrop: avatar.crop ?? null,
            fallbackColor: avatar.fallbackColor,
          })
          .catch(() => undefined);
      }
    } catch {
      // Conservar la vista actual ante un fallo técnico.
    }
    if (this.isCurrentAvatar(revision) && !this.avatarAttempt)
      await this.refreshOwnThumbnail?.().catch(() => undefined);
  }

  async reconcileAvatarAttempt(expectedUploadId?: string): Promise<void> {
    if (this.disposed) return;
    await this.hydrateAvatarAttempt();
    if (this.disposed) return;
    const attempt = this.avatarAttempt;
    if (!attempt || (expectedUploadId && expectedUploadId !== attempt.uploadId))
      return;
    if (this.avatarCheck?.uploadId === attempt.uploadId)
      return this.avatarCheck.promise;

    const work = {
      uploadId: attempt.uploadId,
      promise: this.checkAvatarAttempt(attempt, this.avatarRevision),
    };
    this.avatarCheck = work;
    try {
      await work.promise;
    } finally {
      if (this.avatarCheck === work) this.avatarCheck = undefined;
      this.scheduleAvatarCheck();
    }
  }

  private async checkAvatarAttempt(
    attempt: AvatarAttemptSnapshot,
    revision: number,
  ): Promise<void> {
    let status: AvatarAttemptResponse['status'] | 'INACCESSIBLE' =
      'UNCONFIRMED';
    try {
      const result = await this.client.request<AvatarAttemptResponse>(
        Endpoints.users.avatarAttempt(this.username, attempt.uploadId),
      );
      if (
        result.uploadId === attempt.uploadId &&
        (result.status === 'VALID' ||
          result.status === 'REJECTED' ||
          result.status === 'EXPIRED')
      )
        status = result.status;
    } catch (error) {
      if (error instanceof ApiError) {
        if (error.status === 404) status = 'EXPIRED';
        if (error.status === 403) status = 'INACCESSIBLE';
      }
    }
    if (!this.isCurrentAvatar(revision)) return;

    if (status === 'UNCONFIRMED') {
      this.avatarAttempt = {
        ...attempt,
        nextCheckAt: Date.now() + AVATAR_RECHECK_MS,
      };
      await this.cache
        .saveAvatarAttempt?.(this.avatarAttempt)
        .catch(() => undefined);
      return;
    }

    this.avatarAttempt = null;
    const settlingRevision = ++this.avatarRevision;
    const valid = status === 'VALID';
    if (attempt.visible) {
      this.avatarPresentation.value = valid
        ? {
            uploadId: attempt.uploadId,
            uri: this.avatarPresentation.peek()?.uri ?? null,
            crop: attempt.crop,
            pending: false,
          }
        : {uploadId: null, uri: null, crop: null, pending: false};
    }
    if (valid) this.confirmedAvatarUploadId = attempt.uploadId;
    await this.cache
      .clearAvatarAttempt?.(attempt.uploadId, !valid)
      .catch(() => undefined);
    if (!this.isCurrentAvatar(settlingRevision)) return;
    this.avatarRefreshAt = Date.now() + AVATAR_RECHECK_MS;
    if (status !== 'INACCESSIBLE')
      await this.refreshConfirmedAvatar(settlingRevision);
  }

  getProfileMetadata(): Promise<UserProfileResponse> {
    return this.client.request<UserProfileResponse>(
      Endpoints.users.profile(this.username.toLowerCase()),
    );
  }

  getAvatar(): Promise<AvatarResponse> {
    return this.client.request<AvatarResponse>(
      Endpoints.users.avatar(this.username.toLowerCase()),
    );
  }

  async getUserProfile(): Promise<UserProfile> {
    await this.hydrateAvatarAttempt();
    const revision = this.avatarRevision;
    const [response, lookup] = await Promise.all([
      this.getProfileMetadata(),
      (this.avatarAttempt?.visible ? Promise.resolve(null) : this.getAvatar())
        .then(avatar => ({avatar}))
        .catch((error: unknown) => ({
          missing:
            error instanceof ApiError &&
            (error.status === 404 || error.status === 410),
        })),
    ]);
    const avatar = 'avatar' in lookup ? lookup.avatar : null;
    const mapped = mapUserProfileResponse(response);
    const cached = await this.cache.get().catch(() => null);
    if (this.avatarAttempt?.visible || !this.isCurrentAvatar(revision)) {
      const presentation = this.avatarPresentation.peek();
      return {
        ...mapped,
        photo: presentation?.uri ?? '',
        avatarUploadId: this.confirmedAvatarUploadId,
        avatarCrop: presentation?.crop ?? null,
        fallbackColor: cached?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
      };
    }
    if (avatar) this.confirmedAvatarUploadId = avatar.uploadId;
    const fallbackColor =
      avatar?.fallbackColor ??
      cached?.fallbackColor ??
      DEFAULT_AVATAR_FALLBACK_COLOR;
    const saveMetadata = async (avatarCrop: UserProfile['avatarCrop']) => {
      try {
        await this.cache.saveProfile({
          username: this.username,
          alias: mapped.alias,
          description: mapped.description,
          state: mapped.state,
          fallbackColor,
          avatarCrop,
        });
      } catch {
        /* El perfil remoto sigue disponible si falla el almacenamiento local. */
      }
    };
    const withoutAvatar = async (
      removeCachedImage: boolean,
    ): Promise<UserProfile> => {
      if (removeCachedImage) {
        try {
          await this.cache.removeAvatar();
        } catch {
          /* Caché opcional. */
        }
        await saveMetadata(null);
      }
      return {
        ...mapped,
        photo: removeCachedImage ? '' : (cached?.photo ?? ''),
        fallbackColor,
        avatarUploadId: null,
        avatarCrop: removeCachedImage ? null : (cached?.avatarCrop ?? null),
      };
    };
    if (!avatar) return withoutAvatar('missing' in lookup && lookup.missing);
    if (!avatar.url) return withoutAvatar(true);
    const cropFields = {
      avatarUploadId: avatar.uploadId ?? null,
      avatarCrop: avatar.crop ?? null,
    };
    let image: Blob;
    try {
      const imageResponse = await fetch(avatar.url);
      if (!imageResponse.ok)
        return withoutAvatar(
          imageResponse.status === 404 || imageResponse.status === 410,
        );
      image = await imageResponse.blob();
      if (!isSupportedAvatarSize(image.size)) return withoutAvatar(false);
    } catch {
      return withoutAvatar(false);
    }
    if (!this.isCurrentAvatar(revision))
      return {...mapped, photo: '', fallbackColor};
    if (!cached) await saveMetadata(null);
    let photo = avatar.url;
    try {
      const cachedUri = await this.cache.saveAvatar(image);
      if (cachedUri) {
        photo = cachedUri;
        await saveMetadata(avatar.crop ?? null);
      }
    } catch {
      /* La descarga válida no depende de la caché; no mezclar un recorte nuevo con bytes anteriores. */
    }
    return {...mapped, photo, fallbackColor, ...cropFields};
  }

  async updateUserProfile(
    changes: UpdateUserProfileRequest,
  ): Promise<UserProfile> {
    if (changes.avatarCrop && !isValidAvatarCrop(changes.avatarCrop)) {
      throw new Error('El recorte de la imagen no es válido.');
    }
    const response = await this.client.request<UserProfileResponse>(
      Endpoints.users.profile(this.username.toLowerCase()),
      {method: 'PATCH', body: changes, auth: true},
    );
    const mapped = mapUserProfileResponse(response);
    try {
      const previous = await this.cache.get();
      await this.cache.saveProfile({
        username: this.username,
        alias: mapped.alias,
        description: mapped.description,
        state: mapped.state,
        fallbackColor: previous?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
        avatarCrop: changes.avatarCrop
          ? {
              width: changes.avatarCrop.width,
              height: changes.avatarCrop.height,
              centerX: changes.avatarCrop.centerX,
              centerY: changes.avatarCrop.centerY,
              radius: changes.avatarCrop.radius,
            }
          : (previous?.avatarCrop ?? null),
      });
    } catch {
      /* Caché opcional. */
    }
    return mapped;
  }

  async updateAvatarColor(color: string): Promise<void> {
    await this.client.request<void>(
      Endpoints.users.avatar(this.username.toLowerCase()),
      {
        method: 'PATCH',
        body: {fallbackColor: color},
      },
    );
    try {
      const previous = await this.cache.get();
      if (previous)
        await this.cache.saveProfile({
          username: this.username,
          alias: previous.alias,
          description: previous.description,
          state: previous.state,
          fallbackColor: color,
          avatarCrop: previous.avatarCrop ?? null,
        });
    } catch {
      /* Caché opcional. */
    }
  }

  async deleteAvatar(): Promise<void> {
    this.uploadSequence++;
    await this.hydrateAvatarAttempt();
    await this.client.request<void>(
      Endpoints.users.avatar(this.username.toLowerCase()),
      {
        method: 'DELETE',
      },
    );
    if (this.disposed) return;
    this.avatarRevision++;
    const attempt = this.avatarAttempt;
    this.avatarAttempt = null;
    this.confirmedAvatarUploadId = null;
    this.releasePreviewObjectUrl();
    this.avatarRefreshAt = Date.now() + AVATAR_RECHECK_MS;
    this.scheduleAvatarCheck();
    this.avatarPresentation.value = {
      uploadId: null,
      uri: null,
      crop: null,
      pending: false,
    };
    try {
      if (attempt)
        await this.cache.clearAvatarAttempt?.(attempt.uploadId, true);
      const previous = await this.cache.get();
      await this.cache.removeAvatar();
      if (previous)
        await this.cache.saveProfile({
          username: this.username,
          alias: previous.alias,
          description: previous.description,
          state: previous.state,
          fallbackColor: previous.fallbackColor,
          avatarCrop: null,
        });
    } catch {
      /* Caché opcional. */
    }
  }

  readonly validateAvatarSelection: AvatarSelectionValidator = async ({
    blob,
    mimeType,
  }) => {
    if (!isSupportedAvatarSize(blob.size)) return 'unsupported-format';
    if (this.inspectedAvatars.get(blob) === mimeType) return null;

    try {
      const bytes = await blobBytes(blob);
      if (bytes.length !== blob.size) return 'unsupported-format';
      const reason = inspectAvatarBytes(bytes, mimeType);
      // El selector y el PUT usan el mismo Blob inmutable.
      if (!reason) this.inspectedAvatars.set(blob, mimeType);
      return reason;
    } catch {
      return 'unsupported-format';
    }
  };

  async uploadAvatar(image: PickedAvatarImage): Promise<{uploadId: string}> {
    const upload = ++this.uploadSequence;
    if (
      avatarContentType(image.fileName, image.mimeType) !== image.mimeType ||
      !isSupportedAvatarSize(image.blob.size)
    ) {
      throw new Error('La imagen debe ser PNG, JPG o WEBP y pesar hasta 5 MB.');
    }
    if (image.crop && !isValidAvatarCrop(image.crop)) {
      throw new Error('El recorte de la imagen no es válido.');
    }
    const width = image.width ?? image.crop?.width;
    const height = image.height ?? image.crop?.height;
    if (
      (width !== undefined || height !== undefined) &&
      !isSupportedAvatarDimensions(width ?? 0, height ?? 0)
    ) {
      throw new Error('Las dimensiones de la imagen superan el límite.');
    }
    const inspection = await this.validateAvatarSelection(image);
    if (inspection === 'dimensions-too-large')
      throw new Error('Las dimensiones de la imagen superan el límite.');
    if (inspection)
      throw new Error('La imagen debe ser un PNG, JPG o WEBP válido.');

    const signed = await this.client.request<AvatarUploadResponse>(
      Endpoints.users.avatar(this.username.toLowerCase()),
      {
        method: 'POST',
        body: {
          contentType: image.mimeType,
          ...(image.crop ? {crop: image.crop} : {}),
        },
      },
    );
    const expiresAt = Date.parse(signed.expiresAt);
    if (
      signed.method !== 'PUT' ||
      !Number.isFinite(expiresAt) ||
      expiresAt <= Date.now()
    ) {
      throw new Error(
        'La autorización para subir la imagen venció. Volvé a intentarlo.',
      );
    }
    // La firma cubre los headers recibidos. El PUT no lleva el bearer del gateway.
    let response: Response;
    try {
      response = await fetch(signed.url, {
        method: signed.method,
        headers: signed.headers,
        body: image.blob,
      });
    } catch (error) {
      await this.trackAvatarUpload(upload, signed.uploadId, image, false);
      throw error;
    }
    if (!response.ok) {
      throw new Error(
        response.status === 403
          ? 'La autorización para subir la imagen venció. Volvé a intentarlo.'
          : 'No se pudo subir la imagen. Intentá nuevamente.',
      );
    }
    await this.trackAvatarUpload(upload, signed.uploadId, image, true);
    return {uploadId: signed.uploadId};
  }

  private async trackAvatarUpload(
    upload: number,
    uploadId: string,
    image: PickedAvatarImage,
    visible: boolean,
  ): Promise<void> {
    if (this.disposed || upload !== this.uploadSequence) return;
    await this.hydrateAvatarAttempt();
    if (this.disposed || upload !== this.uploadSequence) return;
    if (!visible && this.avatarAttempt?.visible) return;

    const attempt: AvatarAttemptSnapshot = {
      uploadId,
      confirmedUploadId: this.confirmedAvatarUploadId,
      crop: image.crop ?? null,
      visible,
      nextCheckAt: Date.now() + AVATAR_RECHECK_MS,
    };
    this.avatarRevision++;
    this.avatarAttempt = attempt;
    if (visible) {
      this.releasePreviewObjectUrl();
      if (
        image.uri.startsWith('blob:') &&
        typeof URL.createObjectURL === 'function'
      ) {
        this.previewObjectUrl = URL.createObjectURL(image.blob);
      }
      this.avatarPresentation.value = {
        uploadId,
        uri: this.previewObjectUrl ?? (image.uri || null),
        crop: attempt.crop,
        pending: true,
      };
    }
    this.scheduleAvatarCheck();
    await this.cache
      .saveAvatarAttempt?.(attempt, visible ? image.blob : undefined)
      .catch(() => undefined);
  }
}
