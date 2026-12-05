import {
  Subject,
  Subscription,
  catchError,
  defer,
  finalize,
  map,
  of,
  startWith,
  tap,
  type Observable,
} from 'rxjs';

import type {Consumer} from './consumers';
import type {RepositoryEvent} from './events';
import type {Flattener} from './flatteners';
import type {Mapper} from './mappers';
import type {Store} from './store';

export type RefreshOutcome<Output, Error> =
  | {status: 'success'; value: Output}
  | {status: 'error'; error: Error}
  | {status: 'cancelled'};

export interface Repository<Input, Output, Error> {
  refresh(input: Input): Promise<RefreshOutcome<Output, Error>>;
  clearError(): void;
  dispose(): void;
}

export interface RepositoryConfiguration<
  Input,
  MappedInput,
  Output,
  MappedOutput,
  Error,
> {
  inputMapper: Mapper<Input, MappedInput>;
  outputMapper: Mapper<Output, MappedOutput>;
  errorMapper: Mapper<unknown, Error>;
  consumer: Consumer<MappedInput, Output>;
  flattener: Flattener;
}

type Request<Input, Output, Error> = {
  input: Input;
  resolve: (result: RefreshOutcome<Output, Error>) => void;
  settled: boolean;
  completed: boolean;
  outcome: RefreshOutcome<Output, Error> | null;
};

/**
 * Ejecuta el consumer de un repository y publica loading/success/error en un
 * Store. Cada refresh devuelve un resultado discriminado cuando el consumer
 * termina. Si publica varios valores (caché y luego remoto), el resultado es el
 * último y el store conserva todos los intermedios para la vista.
 */
export class RepositoryImpl<
  Input,
  Output,
  Error,
  MappedInput = Input,
  MappedOutput = Output,
> implements Repository<Input, MappedOutput, Error> {
  private readonly requests = new Subject<
    Request<Input, MappedOutput, Error>
  >();
  private readonly pending = new Set<Request<Input, MappedOutput, Error>>();
  private readonly active = new Set<Request<Input, MappedOutput, Error>>();
  private readonly subscription: Subscription;
  private disposed = false;

  constructor(
    private readonly store: Store<MappedOutput, Error>,
    private readonly config: RepositoryConfiguration<
      Input,
      MappedInput,
      Output,
      MappedOutput,
      Error
    >,
  ) {
    this.subscription = this.requests
      .pipe(config.flattener.flatten(request => this.process(request)))
      .subscribe(event => this.handle(event));
  }

  refresh(input: Input): Promise<RefreshOutcome<MappedOutput, Error>> {
    if (this.disposed) return Promise.resolve({status: 'cancelled'});
    if (this.config.flattener.strategy === 'exhaust' && this.active.size > 0) {
      return Promise.resolve({status: 'cancelled'});
    }

    return new Promise(resolve => {
      const request: Request<Input, MappedOutput, Error> = {
        input,
        resolve,
        settled: false,
        completed: false,
        outcome: null,
      };
      this.pending.add(request);
      this.requests.next(request);
    });
  }

  clearError(): void {
    this.store.clearError();
  }

  dispose(): void {
    if (this.disposed) return;
    this.disposed = true;
    for (const request of [...this.pending]) {
      this.settle(request, {status: 'cancelled'});
    }
    this.subscription.unsubscribe();
    this.requests.complete();
  }

  private process(
    request: Request<Input, MappedOutput, Error>,
  ): Observable<
    RepositoryEvent<MappedOutput, Error, Request<Input, MappedOutput, Error>>
  > {
    return defer(() =>
      this.config.consumer.consume(this.config.inputMapper.map(request.input)),
    ).pipe(
      map(
        (
          output,
        ): RepositoryEvent<
          MappedOutput,
          Error,
          Request<Input, MappedOutput, Error>
        > => ({
          type: 'success',
          request,
          value: this.config.outputMapper.map(output),
        }),
      ),
      catchError((error: unknown) =>
        of<
          RepositoryEvent<
            MappedOutput,
            Error,
            Request<Input, MappedOutput, Error>
          >
        >({
          type: 'error',
          request,
          error: this.config.errorMapper.map(error),
        }),
      ),
      startWith<
        RepositoryEvent<
          MappedOutput,
          Error,
          Request<Input, MappedOutput, Error>
        >
      >({
        type: 'loading',
        request,
      }),
      tap({
        complete: () => {
          request.completed = true;
        },
      }),
      finalize(() => {
        // Si el observable se cortó sin completar (p. ej. switchMap canceló
        // este request porque llegó uno más nuevo) el resultado es cancelled.
        this.settle(
          request,
          request.completed
            ? (request.outcome ?? {status: 'cancelled'})
            : {status: 'cancelled'},
        );
      }),
    );
  }

  private handle(
    event: RepositoryEvent<
      MappedOutput,
      Error,
      Request<Input, MappedOutput, Error>
    >,
  ): void {
    if (event.type === 'loading') {
      this.active.add(event.request);
      this.store.startLoading();
      return;
    }

    if (event.type === 'success') {
      this.store.pushValue(event.value);
      event.request.outcome = {status: 'success', value: event.value};
    } else {
      this.store.pushError(event.error);
      event.request.outcome = {status: 'error', error: event.error};
    }
  }

  private settle(
    request: Request<Input, MappedOutput, Error>,
    result: RefreshOutcome<MappedOutput, Error>,
  ): void {
    if (request.settled) return;
    request.settled = true;
    this.pending.delete(request);
    this.active.delete(request);
    if (this.pending.size === 0) this.store.finishLoading();
    request.resolve(result);
  }
}
