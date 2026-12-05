/** Contrato de persistencia que no presupone el tipo de clave ni el medio físico. */
export interface Cache<TKey, TValue, TInput = TValue> {
  get(key: TKey): Promise<TValue | null>;
  put(key: TKey, value: TInput): Promise<void>;
  remove(key: TKey): Promise<void>;
}
