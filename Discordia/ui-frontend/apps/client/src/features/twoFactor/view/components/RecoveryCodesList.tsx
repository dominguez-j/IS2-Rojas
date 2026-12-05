import {StyleSheet, View} from 'react-native';

import {
  colors,
  PrimaryButton,
  radii,
  SecondaryButton,
  spacing,
  Text,
} from '@discordia/design-system';

export function RecoveryCodesList({
  codes,
  onCopy,
  onDone,
}: {
  codes: string[];
  onCopy: (text: string) => void;
  onDone: () => void;
}) {
  return (
    <View style={styles.container}>
      <Text variant="body" style={styles.warning}>
        Guardá estos códigos en un lugar seguro. Si perdés el teléfono, cada uno
        te deja ingresar una sola vez. No los vamos a volver a mostrar.
      </Text>
      <View style={styles.grid} testID="two-factor-recovery-codes">
        {codes.map(code => (
          <Text key={code} variant="body" selectable style={styles.code}>
            {code}
          </Text>
        ))}
      </View>
      <SecondaryButton
        title="Copiar códigos"
        onPress={() => onCopy(codes.join('\n'))}
        testID="two-factor-copy-codes"
      />
      <PrimaryButton
        title="Ya los guardé"
        onPress={onDone}
        testID="two-factor-codes-done"
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.md,
    marginTop: spacing.md,
  },
  warning: {
    color: colors.warning,
  },
  grid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    gap: spacing.sm,
    padding: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  code: {
    width: 110,
    textAlign: 'center',
    color: colors.textPrimary,
    fontFamily: 'monospace',
  },
});
