import {Pressable, StyleSheet, View} from 'react-native';

import {colors} from '../tokens';
import {DiscordiaMascot} from './DiscordiaMascot';
import {Text} from './Text';

export function Brand({
  onPress,
  accessibilityLabel = 'Ir a la bienvenida',
}: {
  /** Si se pasa, la marca es un link (p. ej. volver a la welcome desde login). */
  onPress?: () => void;
  accessibilityLabel?: string;
} = {}) {
  const content = (
    <>
      <DiscordiaMascot size={36} testID="brand-mascot" />
      <Text variant="body" style={styles.brandText}>
        discordia
      </Text>
    </>
  );

  if (!onPress) {
    return (
      <View style={styles.row} testID="brand">
        {content}
      </View>
    );
  }

  return (
    <View style={styles.center}>
      <Pressable
        accessibilityRole="link"
        accessibilityLabel={accessibilityLabel}
        onPress={onPress}
        hitSlop={8}
        testID="brand"
        style={({pressed}) => [styles.row, pressed && styles.pressed]}>
        {content}
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  // Centra el link sin estirarlo: así solo la marca, y no toda la fila, es tocable.
  center: {alignItems: 'center'},
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 10,
  },
  pressed: {opacity: 0.7},
  brandText: {
    color: colors.textPrimary,
    fontSize: 20,
    fontWeight: '700',
  },
});
