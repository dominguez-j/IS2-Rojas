import {computed, signal, type Signal} from '@preact/signals-react';

type StoreState<T, E> = {
  value: T | null;
  lastValue: T | null;
  error: E | null;
  lastError: E | null;
  isLoading: boolean;
};

/**
 * Estado observable de un repository. `value` conserva el último dato exitoso
 * mientras se refresca: la vista puede seguir mostrando la caché o la respuesta
 * anterior en vez de quedar vacía durante cada consulta.
 *
 * `isLoading` no se apaga con cada emisión porque un mismo refresh puede
 * publicar varios valores (por ejemplo caché y luego remoto): recién termina
 * cuando no quedan requests pendientes.
 */
export class Store<T, E> {
  private readonly state: Signal<StoreState<T, E>>;

  constructor(initialValue: T | null = null) {
    this.state = signal<StoreState<T, E>>({
      value: initialValue,
      lastValue: initialValue,
      error: null,
      lastError: null,
      isLoading: false,
    });
  }

  readonly value = computed(() => this.state.value.value);
  readonly lastValue = computed(() => this.state.value.lastValue);
  readonly error = computed(() => this.state.value.error);
  readonly lastError = computed(() => this.state.value.lastError);
  readonly isLoading = computed(() => this.state.value.isLoading);

  startLoading(): void {
    this.state.value = {
      ...this.state.value,
      error: null,
      isLoading: true,
    };
  }

  finishLoading(): void {
    this.state.value = {
      ...this.state.value,
      isLoading: false,
    };
  }

  pushValue(value: T): void {
    this.state.value = {
      ...this.state.value,
      value,
      lastValue: value,
      error: null,
    };
  }

  pushError(error: E): void {
    this.state.value = {
      ...this.state.value,
      error,
      lastError: error,
    };
  }

  clearError(): void {
    this.state.value = {...this.state.value, error: null};
  }
}
