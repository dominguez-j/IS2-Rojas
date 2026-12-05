import {StyleSheet, View} from 'react-native';

import {colors, radii, spacing} from '../tokens';

export function Card({children}: {children: React.ReactNode}) {
  return <View style={styles.card}>{children}</View>;
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.card,
    borderRadius: radii.md,
    padding: spacing.lg,
    gap: spacing.xs,
  },
});
