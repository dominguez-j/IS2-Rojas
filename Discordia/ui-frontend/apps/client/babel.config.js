// Expo/Metro solo buscan la configuración Babel dentro de la raíz del proyecto
// (apps/client), no en la raíz del monorepo. El transform de signals tiene que
// estar acá además de en el babel.config.js raíz que usa Jest.
module.exports = function (api) {
  api.cache(true);
  return {
    presets: ['babel-preset-expo'],
    plugins: ['module:@preact/signals-react-transform'],
  };
};
