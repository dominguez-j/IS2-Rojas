const fs = require('node:fs');
const path = require('node:path');

const appRoot = path.resolve(__dirname, '../src/app');
const typesDirectory = path.resolve(__dirname, '../.expo/types');

// Expo Router lee esta variable al cargar su generador. Regenerarla antes de
// `tsc` evita que un router.d.ts local y gitignoreado quede desactualizado.
process.env.EXPO_ROUTER_APP_ROOT = appRoot;

fs.mkdirSync(typesDirectory, {recursive: true});

const {
  regenerateDeclarations,
} = require('@expo/router-server/build/typed-routes');

regenerateDeclarations(typesDirectory);
