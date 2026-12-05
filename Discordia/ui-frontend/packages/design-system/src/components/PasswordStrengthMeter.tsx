import {StyleSheet, View} from 'react-native';

import {colors, radii, spacing} from '../tokens';
import {Text} from './Text';

export type PasswordStrength =
  'empty' | 'weak' | 'medium' | 'acceptable' | 'strong';

export type PasswordStrengthMeterProps = {
  level: PasswordStrength;
  label: string;
  testID?: string;
};

const filledSegments: Record<PasswordStrength, number> = {
  empty: 0,
  weak: 1,
  medium: 2,
  acceptable: 3,
  strong: 4,
};

const SEGMENTS = Math.max(...Object.values(filledSegments));

const levelColors: Record<PasswordStrength, string> = {
  empty: colors.pending,
  weak: colors.danger,
  medium: colors.warning,
  acceptable: colors.success,
  strong: colors.success,
};

/** Barra de fuerza de la contraseña, acompañada siempre de su etiqueta textual. */
export function PasswordStrengthMeter({
  level,
  label,
  testID,
}: PasswordStrengthMeterProps) {
  const filled = filledSegments[level];
  const color = levelColors[level];

  return (
    <View style={styles.container} testID={testID}>
      <View style={styles.track} accessibilityRole="progressbar">
        {Array.from({length: SEGMENTS}, (_, index) => (
          <View
            key={index}
            style={[
              styles.segment,
              {backgroundColor: index < filled ? color : colors.pending},
            ]}
          />
        ))}
      </View>
      <Text
        variant="hint"
        style={{color}}
        testID={testID ? `${testID}-label` : undefined}>
        {label}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.xs,
    marginTop: spacing.xs,
  },
  track: {
    flexDirection: 'row',
    gap: spacing.xs,
  },
  segment: {
    flex: 1,
    height: 4,
    borderRadius: radii.sm,
  },
});
