import {
  concatMap,
  exhaustMap,
  mergeMap,
  switchMap,
  type Observable,
  type OperatorFunction,
} from 'rxjs';

export type FlattenerStrategy = 'switch' | 'exhaust' | 'concat' | 'merge';

export interface Flattener {
  readonly strategy: FlattenerStrategy;
  flatten<Input, Output>(
    execute: (input: Input) => Observable<Output>,
  ): OperatorFunction<Input, Output>;
}

/** Cancela la consulta anterior cuando llega una nueva. */
export const switchStrategy: Flattener = {
  strategy: 'switch',
  flatten: execute => switchMap(execute),
};

/** Ignora nuevas consultas mientras hay una en curso. */
export const exhaustStrategy: Flattener = {
  strategy: 'exhaust',
  flatten: execute => exhaustMap(execute),
};

/** Encola las consultas y las ejecuta en orden. */
export const concatStrategy: Flattener = {
  strategy: 'concat',
  flatten: execute => concatMap(execute),
};

/** Ejecuta hasta `concurrency` consultas en paralelo. */
export function mergeStrategy(concurrency: number): Flattener {
  if (!Number.isInteger(concurrency) || concurrency < 1) {
    throw new RangeError('La concurrencia debe ser un entero positivo.');
  }

  return {
    strategy: 'merge',
    flatten: execute => mergeMap(execute, concurrency),
  };
}
