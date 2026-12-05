import {StyleSheet, View} from 'react-native';
import {colors, radii, spacing} from '@discordia/design-system';

/** Reserva la fila de una identidad conocida mientras se resuelve su perfil. */
export function MemberSkeleton({
  username,
  testID,
}: {
  username: string;
  testID: string;
}) {
  return (
    <View
      accessibilityRole="progressbar"
      accessibilityLabel={`Cargando perfil de ${username}`}
      accessibilityState={{busy: true}}
      testID={testID}
      style={styles.row}>
      <View style={styles.avatar} />
      <View style={styles.text}>
        <View style={styles.name} />
        <View style={styles.status} />
      </View>
    </View>
  );
}
const styles = StyleSheet.create({
  row: {
    minHeight: 52,
    paddingVertical: spacing.sm,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  avatar: {
    width: 32,
    height: 32,
    borderRadius: 16,
    backgroundColor: colors.divider,
  },
  text: {flex: 1, gap: spacing.xs},
  name: {
    height: 12,
    width: '70%',
    borderRadius: radii.sm,
    backgroundColor: colors.divider,
  },
  status: {
    height: 8,
    width: '45%',
    borderRadius: radii.sm,
    backgroundColor: colors.input,
  },
});
