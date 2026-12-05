import {StyleSheet, View} from 'react-native';

import {Text} from '../../Text';
import {colors} from '../../../tokens';

export type InputFieldLabelProps = {
  label: string;
  value: string;
  maxInputLength?: number;
  testID?: string;
};

export function InputFieldLabel({
  label,
  value,
  maxInputLength,
  testID,
}: InputFieldLabelProps) {
  // El contador aparece recién cuando hay texto: evita ruido visual tipo `0/40`.
  const safeValue = value ?? '';
  const showCounter = maxInputLength !== undefined && safeValue.length > 0;

  return (
    <View style={styles.labelRow}>
      <Text variant="label">{label}</Text>
      {showCounter ? (
        <Text
          variant="hint"
          testID={`${testID}-counter`}
          style={
            safeValue.length > maxInputLength ? styles.counterOverflow : null
          }>
          {`${safeValue.length}/${maxInputLength}`}
        </Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  labelRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  counterOverflow: {
    color: colors.danger,
  },
});
