import {effect} from '@preact/signals-react';
import {Subject, concat, of, throwError} from 'rxjs';

import type {Consumer} from '../consumers';
import {exhaustStrategy, switchStrategy} from '../flatteners';
import {identityMapper} from '../mappers';
import {RepositoryImpl} from '../repository';
import {Store} from '../store';

function createRepository<Output>(
  consumer: Consumer<void, Output>,
  flattener = switchStrategy,
) {
  const store = new Store<Output, unknown>();
  const repository = new RepositoryImpl<void, Output, unknown>(store, {
    inputMapper: identityMapper<void>(),
    outputMapper: identityMapper<Output>(),
    errorMapper: identityMapper<unknown>(),
    consumer,
    flattener,
  });
  return {repository, store};
}

describe('Store', () => {
  it('conserva el último valor mientras carga y después de un error', () => {
    const store = new Store<string, Error>();

    store.pushValue('cache');
    store.startLoading();

    expect(store.value.value).toBe('cache');
    expect(store.lastValue.value).toBe('cache');
    expect(store.isLoading.value).toBe(true);

    store.pushError(new Error('sin red'));

    expect(store.value.value).toBe('cache');
    expect(store.lastValue.value).toBe('cache');
    expect(store.error.value).toBeInstanceOf(Error);
    expect(store.isLoading.value).toBe(true);

    store.finishLoading();
    expect(store.isLoading.value).toBe(false);
  });

  it('limpia el error sin perder el valor', () => {
    const store = new Store<string, Error>();
    store.pushValue('cache');
    store.pushError(new Error('sin red'));

    store.clearError();

    expect(store.error.value).toBeNull();
    expect(store.value.value).toBe('cache');
  });
});

describe('RepositoryImpl', () => {
  it('publica todos los valores y resuelve recién cuando termina el consumer', async () => {
    const subject = new Subject<string>();
    const {repository, store} = createRepository({consume: () => subject});
    const published: (string | null)[] = [];
    const dispose = effect(() => {
      published.push(store.value.value);
    });

    try {
      const pending = repository.refresh(undefined);
      expect(store.isLoading.value).toBe(true);

      subject.next('cache');
      expect(store.value.value).toBe('cache');
      expect(store.isLoading.value).toBe(true);

      subject.next('remote');
      subject.complete();

      await expect(pending).resolves.toEqual({
        status: 'success',
        value: 'remote',
      });
      expect(published).toEqual([null, 'cache', 'remote']);
      expect(store.isLoading.value).toBe(false);
    } finally {
      dispose();
    }
  });

  it('conserva la caché publicada y devuelve error si falla el remoto', async () => {
    const {repository, store} = createRepository({
      consume: () =>
        concat(
          of('cache'),
          throwError(() => new Error('sin red')),
        ),
    });

    const outcome = await repository.refresh(undefined);

    expect(outcome.status).toBe('error');
    expect(store.value.value).toBe('cache');
    expect(store.error.value).toMatchObject({message: 'sin red'});
    expect(store.isLoading.value).toBe(false);
  });

  it('cancela el refresh anterior con switch y descarta su respuesta tardía', async () => {
    const first = new Subject<string>();
    const second = new Subject<string>();
    let calls = 0;
    const {repository, store} = createRepository({
      consume: () => (++calls === 1 ? first : second),
    });

    const firstPending = repository.refresh(undefined);
    first.next('viejo');
    const secondPending = repository.refresh(undefined);

    await expect(firstPending).resolves.toEqual({status: 'cancelled'});
    expect(store.isLoading.value).toBe(true);

    first.next('tarde');
    expect(store.value.value).toBe('viejo');

    second.next('nuevo');
    second.complete();
    await expect(secondPending).resolves.toEqual({
      status: 'success',
      value: 'nuevo',
    });
    expect(store.value.value).toBe('nuevo');
    expect(store.isLoading.value).toBe(false);
  });

  it('ignora un refresh concurrente con exhaust', async () => {
    const subject = new Subject<string>();
    const {repository} = createRepository(
      {consume: () => subject},
      exhaustStrategy,
    );

    const firstPending = repository.refresh(undefined);
    await expect(repository.refresh(undefined)).resolves.toEqual({
      status: 'cancelled',
    });

    subject.next('uno');
    subject.complete();

    await expect(firstPending).resolves.toEqual({
      status: 'success',
      value: 'uno',
    });
  });

  it('resuelve cancelled y no publica nada si se dispone antes de terminar', async () => {
    const subject = new Subject<string>();
    const {repository, store} = createRepository({consume: () => subject});

    const pending = repository.refresh(undefined);
    repository.dispose();

    await expect(pending).resolves.toEqual({status: 'cancelled'});
    subject.next('tarde');
    expect(store.value.value).toBeNull();
    expect(store.isLoading.value).toBe(false);
  });
});
