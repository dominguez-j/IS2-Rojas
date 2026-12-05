import {batch, signal} from '@preact/signals-react';
import {
  catchError,
  concat,
  defer,
  EMPTY,
  firstValueFrom,
  from,
  mergeMap,
  of,
  toArray,
  type ObservableInput,
} from 'rxjs';

import type {
  CachedPublicProfile,
  CachedThumbnail,
} from '../../../shared/cache/PublicProfileCacheStore';
import type {Consumer} from '../../../shared/repository/consumers';
import {
  mergeStrategy,
  switchStrategy,
} from '../../../shared/repository/flatteners';
import {identityMapper} from '../../../shared/repository/mappers';
import {
  RepositoryImpl,
  type RefreshOutcome,
} from '../../../shared/repository/repository';
import {Store} from '../../../shared/repository/store';

const PROFILE_BATCH_SIZE = 8;
export const PROFILE_CONCURRENCY = 4;

/**
 * Emite primero la copia local y después la consulta liviana confirmada por el
 * backend. La vista nunca espera a la red para mostrar alias y miniatura.
 */
class SummaryConsumer implements Consumer<void, CachedPublicProfile> {
  constructor(
    private readonly username: string,
    private readonly loadCached: (
      username: string,
    ) => Promise<CachedPublicProfile | null>,
    private readonly loadRemote: (
      username: string,
    ) => Promise<CachedPublicProfile>,
  ) {}

  consume(): ObservableInput<CachedPublicProfile> {
    const cached$ = defer(() => this.loadCached(this.username)).pipe(
      catchError(() => of(null)),
      mergeMap(summary => (summary ? of(summary) : EMPTY)),
    );
    const remote$ = defer(() => this.loadRemote(this.username));
    return concat(cached$, remote$);
  }
}

/** Entrada reactiva de un username dentro del catálogo del provider. */
export class PublicProfileCatalogEntry {
  readonly store = new Store<CachedPublicProfile, unknown>();
  readonly thumbnail = signal<CachedThumbnail | null>(null);
  private readonly repository: RepositoryImpl<
    void,
    CachedPublicProfile,
    unknown
  >;

  constructor(
    private readonly username: string,
    loadCached: (username: string) => Promise<CachedPublicProfile | null>,
    loadRemote: (username: string) => Promise<CachedPublicProfile>,
  ) {
    this.repository = new RepositoryImpl(this.store, {
      inputMapper: identityMapper<void>(),
      outputMapper: {map: value => this.project(value)},
      errorMapper: identityMapper<unknown>(),
      consumer: new SummaryConsumer(username, loadCached, loadRemote),
      flattener: switchStrategy,
    });
  }

  project(summary: CachedPublicProfile): CachedPublicProfile {
    const thumbnail = this.thumbnail.peek();
    return thumbnail ? {...summary, ...thumbnail} : summary;
  }

  publishThumbnail(thumbnail: CachedThumbnail): void {
    batch(() => {
      this.thumbnail.value = thumbnail;
      const summary = this.store.value.peek();
      if (summary) this.store.pushValue(this.project(summary));
    });
  }

  refresh(): Promise<RefreshOutcome<CachedPublicProfile, unknown>> {
    return this.repository.refresh(undefined);
  }

  dispose(): void {
    this.repository.dispose();
  }
}

/**
 * Catálogo de resúmenes públicos del provider de perfil. Vive en una instancia
 * de `HttpPublicProfileRepository`, no en un singleton de módulo: cada sesión
 * autenticada tiene su propio conjunto de stores y puede descartarlo.
 */
export class PublicProfileCatalog {
  private readonly entries = new Map<string, PublicProfileCatalogEntry>();
  private readonly pendingUsers = new Map<string, Promise<void>>();
  private readonly requestedUsers = new Set<string>();
  private remoteQueue: Promise<void> = Promise.resolve();
  private readonly revisions = new Map<string, number>();
  private disposed = false;

  constructor(
    private readonly loadCached: (
      username: string,
    ) => Promise<CachedPublicProfile | null>,
    private readonly loadRemote: (
      username: string,
    ) => Promise<CachedPublicProfile>,
  ) {}

  forUser(username: string): PublicProfileCatalogEntry {
    const key = username.toLowerCase();
    let entry = this.entries.get(key);
    if (!entry) {
      entry = new PublicProfileCatalogEntry(
        key,
        this.loadCached,
        this.loadRemote,
      );
      this.entries.set(key, entry);
    }
    return entry;
  }

  async refresh(
    username: string,
  ): Promise<RefreshOutcome<CachedPublicProfile, unknown>> {
    await this.refreshMany([username]);
    if (this.disposed) return {status: 'cancelled'};
    const store = this.forUser(username).store;
    if (store.error.value) return {status: 'error', error: store.error.value};
    const value = store.value.value;
    return value ? {status: 'success', value} : {status: 'cancelled'};
  }

  /** Reutiliza lo solicitado por miembros u otras superficies durante esta sesión. */
  ensureMany(usernames: string[]): Promise<void> {
    const unique = [
      ...new Set(usernames.map(username => username.toLowerCase())),
    ];
    const missing = unique.filter(
      username => !this.requestedUsers.has(username),
    );
    const refresh = this.refreshMany(missing);
    return Promise.all([
      refresh,
      ...unique.flatMap(username => this.pendingUsers.get(username) ?? []),
    ]).then(() => undefined);
  }

  /** Publica caché primero; comparte usuarios en vuelo aunque difieran los lotes. */
  refreshMany(usernames: string[]): Promise<void> {
    if (this.disposed) return Promise.resolve();
    const unique = [
      ...new Set(usernames.map(username => username.toLowerCase())),
    ];
    const existing = unique.flatMap(
      username => this.pendingUsers.get(username) ?? [],
    );
    const missing = unique.filter(username => !this.pendingUsers.has(username));
    if (missing.length === 0)
      return Promise.all(existing).then(() => undefined);
    const request = this.refreshBatches(missing).finally(() => {
      for (const username of missing) {
        if (this.pendingUsers.get(username) === request)
          this.pendingUsers.delete(username);
      }
    });
    for (const username of missing) {
      this.requestedUsers.add(username);
      this.pendingUsers.set(username, request);
    }
    return Promise.all([...new Set(existing), request]).then(() => undefined);
  }

  private async refreshBatches(usernames: string[]): Promise<void> {
    const revisions = new Map(
      usernames.map(username => {
        const revision = (this.revisions.get(username) ?? 0) + 1;
        this.revisions.set(username, revision);
        return [username, revision] as const;
      }),
    );
    // Un refresh más reciente o el cierre de sesión invalida las publicaciones tardías.
    const current = (username: string) =>
      !this.disposed &&
      this.revisions.get(username) === revisions.get(username);
    const cached = await Promise.all(
      usernames.map(async username => ({
        username,
        value: await this.loadCached(username).catch(() => null),
      })),
    );
    batch(() => {
      for (const {username, value} of cached) {
        if (!current(username)) continue;
        const entry = this.forUser(username);
        const {store} = entry;
        if (value && !store.value.value) store.pushValue(entry.project(value));
        store.startLoading();
      }
    });
    // La cola limita a cuatro usuarios aun con listas y mensajes que se montan juntos.
    // La lectura de caché queda fuera: los perfiles locales no esperan esa cola.
    const remote = this.remoteQueue.then(async () => {
      for (
        let offset = 0;
        offset < usernames.length && !this.disposed;
        offset += PROFILE_BATCH_SIZE
      ) {
        const chunk = usernames
          .slice(offset, offset + PROFILE_BATCH_SIZE)
          .filter(current);
        const flatten = mergeStrategy(PROFILE_CONCURRENCY);
        const results = await firstValueFrom(
          from(chunk).pipe(
            flatten.flatten(username =>
              defer(async () => {
                try {
                  const value = await this.loadRemote(username);
                  return {
                    username,
                    outcome: {status: 'success' as const, value},
                  };
                } catch (error) {
                  return {username, outcome: {status: 'error' as const, error}};
                }
              }),
            ),
            toArray(),
          ),
        );
        batch(() => {
          for (const {username, outcome} of results) {
            if (!current(username)) continue;
            const entry = this.forUser(username);
            const {store} = entry;
            if (outcome.status === 'success')
              store.pushValue(entry.project(outcome.value));
            else store.pushError(outcome.error);
            store.finishLoading();
          }
        });
      }
    });
    this.remoteQueue = remote.catch(() => undefined);
    await remote;
  }

  dispose(): void {
    this.disposed = true;
    for (const entry of this.entries.values()) entry.dispose();
    this.entries.clear();
    this.requestedUsers.clear();
    this.pendingUsers.clear();
  }
}
