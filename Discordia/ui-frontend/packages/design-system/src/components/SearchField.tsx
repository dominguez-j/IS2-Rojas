import {useState} from 'react';
import {StyleSheet, TextInput, View} from 'react-native';
import type {StyleProp, TextStyle, ViewStyle} from 'react-native';

import {colors, minTouchTarget, radii, spacing} from '../tokens';
import {InputPlaceholder} from './InputPlaceholder';

export type SearchFieldProps = {
  value: string;
  onChangeText: (text: string) => void;
  /** Describe qué se busca: es a la vez el placeholder y la etiqueta accesible. */
  placeholder: string;
  accessibilityLabel?: string;
  /** Acción al presionar buscar/enter en el teclado; el filtro lo decide quien lo usa. */
  onSubmitEditing?: () => void;
  /** Margen externo: el buscador vive en columnas angostas y en páginas anchas. */
  style?: StyleProp<ViewStyle>;
  testID?: string;
};

/**
 * Cuadro de búsqueda sin etiqueta: el input, el placeholder superpuesto y el
 * borde de foco de los buscadores de listas (miembros, conversaciones, roles).
 *
 * El alto táctil es `minTouchTarget` y lo toma el input, no el shell: si el
 * alto lo pusiera el contenedor, solo sería pulsable la franja del texto y en
 * Android quedaría de 0 (un hijo con `flex` dentro de una columna de alto
 * automático no mide nada). El `lineHeight` del input y del placeholder vale lo
 * mismo para que ambos textos caigan en la misma línea sin ajuste por plataforma.
 *
 * El placeholder se dibuja con `InputPlaceholder` (una línea con `…`) y el
 * nativo queda transparente: ese es el que anuncia el lector de pantalla y el
 * que consultan los tests con `getByPlaceholderText`.
 */
export function SearchField({
  value,
  onChangeText,
  placeholder,
  accessibilityLabel,
  onSubmitEditing,
  style,
  testID,
}: SearchFieldProps) {
  const [isFocused, setIsFocused] = useState(false);

  return (
    <View
      testID={testID ? `${testID}-shell` : undefined}
      style={[styles.shell, isFocused ? styles.shellFocused : null, style]}>
      <TextInput
        testID={testID}
        accessibilityLabel={accessibilityLabel ?? placeholder}
        style={[styles.input, noNativeFocusRing]}
        placeholder={placeholder}
        placeholderTextColor="transparent"
        underlineColorAndroid="transparent"
        autoCapitalize="none"
        autoCorrect={false}
        returnKeyType="search"
        value={value}
        onChangeText={onChangeText}
        onSubmitEditing={onSubmitEditing}
        onFocus={() => setIsFocused(true)}
        onBlur={() => setIsFocused(false)}
      />
      {value ? null : (
        <InputPlaceholder text={placeholder} style={styles.placeholder} />
      )}
    </View>
  );
}

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

const styles = StyleSheet.create({
  // Fila sin padding vertical: el alto lo da el input, para que toda la caja
  // sea pulsable y no solo la franja de texto.
  shell: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.sm,
    minHeight: minTouchTarget,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  shellFocused: {
    borderColor: colors.accent,
  },
  input: {
    flex: 1,
    minWidth: 0,
    minHeight: minTouchTarget,
    borderWidth: 0,
    borderColor: 'transparent',
    outlineWidth: 0,
    outlineColor: 'transparent',
    padding: 0,
    backgroundColor: 'transparent',
    color: colors.textPrimary,
    // `lineHeight` igual al alto táctil centra el texto en iOS, Android y web; en
    // Android el `textAlignVertical` es lo que alinea la caja del input.
    lineHeight: minTouchTarget,
    textAlignVertical: 'center',
    fontSize: 13,
  },
  placeholder: {
    left: spacing.sm,
    right: spacing.sm,
    top: 0,
    lineHeight: minTouchTarget,
    fontSize: 13,
  },
});
