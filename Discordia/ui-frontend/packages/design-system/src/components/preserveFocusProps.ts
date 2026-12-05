import type {ComponentProps} from 'react';
import {View} from 'react-native';

// Mantiene el foco en el trigger mientras se elige una opción en un popover web.
export const preserveFocusProps = {
  onMouseDown: (event: {preventDefault: () => void}) => event.preventDefault(),
} as unknown as ComponentProps<typeof View>;
