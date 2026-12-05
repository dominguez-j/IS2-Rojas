// Configuración usada por Jest. Expo/Metro resuelven la suya desde
// apps/client/babel.config.js.
module.exports = function (api) {
  api.cache(true);
  return {
    presets: ['babel-preset-expo'],
    plugins: [
      // Suscribe automáticamente los componentes/hooks que leen `.value` de un
      // signal. Debe ejecutarse antes del plugin de Reanimated.
      'module:@preact/signals-react-transform',
      'react-native-reanimated/plugin',
    ],
  };
};
