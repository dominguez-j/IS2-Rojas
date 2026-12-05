const {defineConfig} = require('eslint/config');
const expoConfig = require('eslint-config-expo/flat');

module.exports = defineConfig([
  expoConfig,
  {
    ignores: [
      '**/.expo/**',
      '**/dist/**',
      '**/web-build/**',
      '**/node_modules/**',
      '**/coverage/**',
    ],
  },
  {
    // `jest.setup.js` corre dentro del sandbox de Jest, donde `jest` existe, y
    // los scripts Node usan CommonJS con `__dirname`. eslint-config-expo no
    // incluye esas globals, así que acá se declaran en vez de apagar no-undef.
    files: ['jest.setup.js'],
    languageOptions: {
      globals: {jest: 'readonly'},
    },
  },
  {
    files: ['apps/client/scripts/**/*.cjs'],
    languageOptions: {
      globals: {__dirname: 'readonly'},
    },
  },
  {
    // El scroll de las vistas es CustomScroll del design system: además del
    // indicador propio, aplica `automaticallyAdjustKeyboardInsets` en iOS para
    // que el teclado no tape el campo enfocado. Un ScrollView pelado no lo
    // hace (ver docs/design-system-components.md, fila de CustomScroll).
    // `allowTypeImports` deja pasar los `import type {ScrollView}` que solo
    // se usan para tipar refs.
    files: ['apps/client/src/**/*.{ts,tsx}'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          paths: [
            {
              name: 'react-native',
              importNames: ['ScrollView'],
              allowTypeImports: true,
              message:
                'Usá CustomScroll de @discordia/design-system en vez de ScrollView: aplica automaticallyAdjustKeyboardInsets en iOS para que el teclado no tape el campo enfocado. Un ScrollView pelado deja el input bajo el teclado en mobile.',
            },
          ],
        },
      ],
    },
  },
]);
