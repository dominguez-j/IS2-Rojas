/** Evento interno del pipeline; el request permite resolver la promesa de refresh. */
export type RepositoryEvent<T, E, Request> =
  | {type: 'loading'; request: Request}
  | {type: 'success'; request: Request; value: T}
  | {type: 'error'; request: Request; error: E};
