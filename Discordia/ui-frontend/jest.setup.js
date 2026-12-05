// RN exposes components through lazy getters. Initialize the native primitives
// during test setup so their module loading/transformation is not charged to
// the first render's 5-second test timeout (particularly slow on WSL /mnt/d).
// Keep the preset's real components/mocks; do not replace form or event logic.
// React 19 consulta esta bandera antes de aceptar actualizaciones asíncronas
// dentro de `act`. Jest no la define por sí solo y, sin ella, cada efecto que
// resuelve una promesa imprime "environment is not configured to support act".
Object.defineProperty(globalThis, 'IS_REACT_ACT_ENVIRONMENT', {
  configurable: true,
  get: () => true,
  set: () => {},
});

// Estos componentes hacen cargas nativas asíncronas al montarse. En Jest no
// existe una fuente o superficie de blur real; mantener el contrato visual
// evita setState tardíos sin reemplazar la lógica de los componentes propios.
jest.mock('expo-font', () => ({
  ...jest.requireActual('expo-font'),
  isLoaded: () => true,
  loadAsync: jest.fn().mockResolvedValue(undefined),
}));

jest.mock('expo-blur', () => {
  const {View} = require('react-native');
  return {BlurView: View};
});

// Los sonidos de interfaz son feedback no funcional. En Jest no hay backend
// nativo de audio; este mock conserva la API que consumen los hooks sin abrir
// dispositivos ni dejar recursos pendientes entre suites.
jest.mock('expo-audio', () => ({
  useAudioPlayer: () => ({
    seekTo: jest.fn().mockResolvedValue(undefined),
    play: jest.fn(),
    pause: jest.fn(),
    loop: false,
  }),
}));

// FlatList agenda lotes con setTimeout aun cuando el test ya renderizó todos
// los elementos. Los tests validan el contenido y las interacciones, no el
// algoritmo de virtualización nativo, así que se usa una lista síncrona.
jest.mock('@react-native/virtualized-lists/Lists/VirtualizedList', () => {
  const React = require('react');
  const {View} = require('react-native');

  const renderComponent = component => {
    if (!component) return null;
    return React.isValidElement(component)
      ? component
      : React.createElement(component);
  };

  const VirtualizedList = React.forwardRef(function MockVirtualizedList(
    {
      data,
      getItem,
      getItemCount,
      keyExtractor,
      ListEmptyComponent,
      ListHeaderComponent,
      renderItem,
      onContentSizeChange,
      onLayout,
      onScroll,
      scrollEventThrottle,
      showsVerticalScrollIndicator,
      style,
      testID,
    },
    _ref,
  ) {
    const count = getItemCount(data);
    const separators = {
      highlight: jest.fn(),
      unhighlight: jest.fn(),
      updateProps: jest.fn(),
    };

    return React.createElement(
      View,
      {
        onContentSizeChange,
        onLayout,
        onScroll,
        scrollEventThrottle,
        showsVerticalScrollIndicator,
        style,
        testID,
      },
      renderComponent(ListHeaderComponent),
      count === 0 ? renderComponent(ListEmptyComponent) : null,
      Array.from({length: count}, (_, index) => {
        const item = getItem(data, index);
        return React.createElement(
          React.Fragment,
          {key: keyExtractor ? keyExtractor(item, index) : String(index)},
          renderItem({item, index, separators}),
        );
      }),
    );
  });

  return {__esModule: true, default: VirtualizedList};
});

const ReactNative = require('react-native');

for (const name of [
  'View',
  'Text',
  'TextInput',
  'ScrollView',
  'TouchableOpacity',
  'ActivityIndicator',
]) {
  void ReactNative[name];
}
void ReactNative.Animated.View;
void ReactNative.Animated.Text;
