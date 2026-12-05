import type {StyleProp, TextStyle} from 'react-native';
import {StyleSheet, Text} from 'react-native';

import {colors} from '../tokens';

type InputPlaceholderProps = {
  text: string;
  /** Réplica el padding y la tipografía del input sobre el que se superpone. */
  style?: StyleProp<TextStyle>;
};

/**
 * Placeholder visible de una sola línea: si no entra completo, se corta con
 * "…" en lugar de quedar a medio cortar.
 *
 * `TextInput.placeholder` se corta a secas en web, iOS y Android (ninguna de
 * las tres le pone elipsis), así que el placeholder nativo se deja en
 * transparente y este texto se dibuja encima, solo mientras el input está
 * vacío. El nativo no se borra porque es el que leen los lectores de
 * pantalla y el que consultan los tests con `getByPlaceholderText`.
 *
 * Va dentro del contenedor que tiene el mismo ancho y origen que el texto del
 * input, no del shell que lo rodea si hay íconos al costado.
 */
export function InputPlaceholder({text, style}: InputPlaceholderProps) {
  return (
    <Text
      accessibilityElementsHidden
      importantForAccessibility="no-hide-descendants"
      numberOfLines={1}
      ellipsizeMode="tail"
      style={[styles.text, style]}>
      {text}
    </Text>
  );
}

const styles = StyleSheet.create({
  text: {
    position: 'absolute',
    color: colors.placeholder,
    // En estilo y no como prop: RN Web depreca `pointerEvents` en props.
    pointerEvents: 'none',
  },
});
