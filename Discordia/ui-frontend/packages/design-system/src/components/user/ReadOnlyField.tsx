import type {ReactNode} from 'react';
import {StyleSheet, View} from 'react-native';

import {spacing} from '../../tokens';
import {Text} from '../Text';

export type ReadOnlyFieldProps = {
  label: string;
  children: ReactNode;
  testID?: string;
};

export function ReadOnlyField({label, children, testID}: ReadOnlyFieldProps) {
  return (
    <View style={styles.field} testID={testID ?? `readonly-field-${label}`}>
      <Text variant="label">{label}</Text>
      <View
        style={styles.value}
        testID={testID ? `${testID}-value` : `readonly-field-${label}-value`}>
        {children}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  field: {
    width: '100%',
    gap: spacing.xs,
  },
  value: {
    width: '100%',
  },
});
