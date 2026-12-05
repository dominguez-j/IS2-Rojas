import {tokenStorage} from '../src/tokenStorage.web';

it('bloquea la restauración web tras salir y habilita un login nuevo', async () => {
  const previousWindow = global.window;
  const values = new Map<string, string>();
  Object.defineProperty(global, 'window', {
    configurable: true,
    value: {
      localStorage: {
        getItem: (key: string) => values.get(key) ?? null,
        setItem: (key: string, value: string) => {
          values.set(key, value);
        },
        removeItem: (key: string) => {
          values.delete(key);
        },
      },
    },
  });
  try {
    await tokenStorage.setTokens('access');
    await tokenStorage.clear();
    expect(tokenStorage.isSignedOut?.()).toBe(true);
    expect(values.get('discordia.signedOut')).toBe('1');

    await tokenStorage.setTokens('new-access');
    expect(tokenStorage.isSignedOut?.()).toBe(false);
    expect(values.has('discordia.signedOut')).toBe(false);
  } finally {
    Object.defineProperty(global, 'window', {
      configurable: true,
      value: previousWindow,
    });
  }
});
