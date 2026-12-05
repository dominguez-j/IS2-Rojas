module.exports = {
  preset: 'jest-expo',
  // react-native-reanimated (v4, sobre react-native-worklets) necesita este
  // resolver en tests: sin él, Jest intenta cargar los módulos nativos
  // (.native.ts) en vez del mock que corre en Node.
  resolver: 'react-native-worklets/jest/resolver.js',
  setupFilesAfterEnv: ['<rootDir>/jest.setup.js'],
  // Mock oficial de safe-area-context: insets en cero sin necesidad de provider.
  moduleNameMapper: {
    // En jsdom (tests .web) la condición "browser" resuelve el build ESM de
    // signals, que Jest no transforma dentro de node_modules. Forzamos el
    // build CommonJS también para esos tests.
    '^@preact/signals-react/runtime$':
      '<rootDir>/node_modules/@preact/signals-react/runtime/dist/runtime.js',
    '^@preact/signals-react$':
      '<rootDir>/node_modules/@preact/signals-react/dist/signals.js',
    '^@preact/signals-core$':
      '<rootDir>/node_modules/@preact/signals-core/dist/signals-core.js',
    '^react-native-safe-area-context$':
      '<rootDir>/scripts/safeAreaContextMock.js',
  },
  maxWorkers: 2,
  roots: ['<rootDir>/apps/client', '<rootDir>/packages'],
  testMatch: [
    '**/__tests__/**/*.(test|spec).ts',
    '**/__tests__/**/*.(test|spec).tsx',
  ],
  collectCoverageFrom: [
    'apps/client/src/**/*.{ts,tsx}',
    'packages/*/src/**/*.{ts,tsx}',
    '!**/*.d.ts',
    '!apps/client/src/app/**',
  ],
};
