// Mock CJS de react-native-safe-area-context para tests: insets en cero y
// SafeAreaView como View, sin necesidad de SafeAreaProvider.
const React = require('react');
const {View} = require('react-native');

const insets = {top: 0, bottom: 0, left: 0, right: 0};
const frame = {x: 0, y: 0, width: 320, height: 640};

module.exports = {
  useSafeAreaInsets: () => insets,
  useSafeAreaFrame: () => frame,
  SafeAreaView: ({children, ...rest}) =>
    React.createElement(View, rest, children),
  SafeAreaProvider: ({children}) => children,
  SafeAreaInsetsContext: React.createContext(insets),
  SafeAreaFrameContext: React.createContext(frame),
  initialWindowMetrics: {frame, insets},
};
