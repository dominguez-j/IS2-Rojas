import {useWindowDimensions} from 'react-native';

const COMPACT_BREAKPOINT = 900;

/** Por debajo de este ancho se usa navegación de una sola pantalla. */
export function useIsCompactLayout(): boolean {
  const {width} = useWindowDimensions();
  return width < COMPACT_BREAKPOINT;
}
