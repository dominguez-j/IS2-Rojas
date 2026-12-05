import {pendingCheckout} from '../data/pendingCheckout.web';

describe('pendingCheckout (web)', () => {
  const originalStorage = globalThis.localStorage;

  afterEach(() => {
    Object.defineProperty(globalThis, 'localStorage', {
      value: originalStorage,
      configurable: true,
    });
  });

  it('guarda la compra en localStorage para retomarla desde cualquier pestaña', () => {
    const values = new Map<string, string>();
    Object.defineProperty(globalThis, 'localStorage', {
      configurable: true,
      value: {
        getItem: (key: string) => values.get(key) ?? null,
        setItem: (key: string, value: string) => values.set(key, value),
        removeItem: (key: string) => values.delete(key),
      },
    });

    pendingCheckout.remember('purchase-1');
    expect(pendingCheckout.recall()).toBe('purchase-1');
    pendingCheckout.forget();
    expect(pendingCheckout.recall()).toBeNull();
  });

  it('si el navegador bloquea el almacenamiento no rompe la pantalla', () => {
    const blocked = () => {
      throw new Error('SecurityError');
    };
    Object.defineProperty(globalThis, 'localStorage', {
      configurable: true,
      value: {getItem: blocked, setItem: blocked, removeItem: blocked},
    });

    expect(() => pendingCheckout.remember('purchase-1')).not.toThrow();
    expect(pendingCheckout.recall()).toBeNull();
    expect(() => pendingCheckout.forget()).not.toThrow();
  });
});
