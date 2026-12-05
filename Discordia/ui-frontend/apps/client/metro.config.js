const {getDefaultConfig} = require('expo/metro-config');
const path = require('path');

const projectRoot = __dirname;
const workspaceRoot = path.resolve(projectRoot, '../..');

const config = getDefaultConfig(projectRoot);

config.watchFolders = [workspaceRoot];

config.resolver.nodeModulesPaths = [
  path.resolve(projectRoot, 'node_modules'),
  path.resolve(workspaceRoot, 'node_modules'),
];

// El transform de signals inyecta `require('@preact/signals-react/runtime')`
// (condición `require` → .js) y la app hace `import {signal}` (condición
// `import` → .mjs). En native eso carga dos copias de `@preact/signals-core`:
// `useSignals` no se entera de las signals de la app, los componentes no se
// re-renderizan y la pantalla queda vacía tras el login. Sin `import`, ambas
// rutas resuelven al mismo archivo; en web gana `browser`, como hasta ahora.
const SIGNALS_PACKAGE = /^@preact\/signals(-core|-react)?(\/|$)/;
const defaultResolveRequest = config.resolver.resolveRequest;

config.resolver.resolveRequest = (context, moduleName, platform) => {
  const resolve = defaultResolveRequest ?? context.resolveRequest;
  if (!SIGNALS_PACKAGE.test(moduleName)) {
    return resolve(context, moduleName, platform);
  }
  return resolve(
    {
      ...context,
      isESMImport: false,
      unstable_conditionNames: context.unstable_conditionNames.filter(
        name => name !== 'import',
      ),
    },
    moduleName,
    platform,
  );
};

module.exports = config;
