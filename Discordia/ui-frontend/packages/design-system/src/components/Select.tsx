import {Pressable, StyleSheet, View} from 'react-native';

import {Icon} from '../components/icons/Icon';
import {colors, minTouchTarget, radii, spacing} from '../tokens';
import {Text as DSText} from '../components/Text';

type SelectOption = {label: string; value: string};

export type SelectProps = {
  testID: string;
  label: string;
  placeholder: string;
  hint: string;
  value: string;
  onValueChange: (value: string) => void;
  onBlur: () => void;
  error?: string;
  isValid?: boolean;
  editable: boolean;
  options: SelectOption[];
};

export function Select({
  testID,
  label,
  placeholder,
  hint,
  value,
  onValueChange,
  onBlur,
  error,
  isValid,
  editable,
  options,
}: SelectProps) {
  const selectedOption = options.find(opt => opt.value === value);

  return (
    <View style={styles.container} testID={testID}>
      <DSText variant="label" style={styles.label}>
        {label}
      </DSText>
      <Pressable
        style={[
          styles.select,
          !editable && styles.selectDisabled,
          error ? styles.selectError : isValid ? styles.selectValid : null,
        ]}
        onPress={editable ? () => {} : undefined}
        disabled={!editable}
        accessibilityRole="combobox"
        accessibilityLabel={label}
        accessibilityValue={{text: selectedOption?.label ?? placeholder}}
        onBlur={onBlur}>
        <View style={styles.selectContent}>
          <DSText
            variant="body"
            style={[
              styles.selectText,
              !selectedOption ? styles.selectPlaceholder : null,
            ]}>
            {selectedOption?.label ?? placeholder}
          </DSText>
          <Icon
            name="chevronRight"
            color={editable ? colors.textMuted : colors.placeholder}
            width={20}
            height={20}
          />
        </View>
      </Pressable>
      {(error || hint) && (
        <DSText
          variant="label"
          style={[styles.helper, error ? styles.errorText : styles.hintText]}>
          {error ?? hint}
        </DSText>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.xs,
  },
  label: {
    color: colors.textMuted,
  },
  select: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.md,
    backgroundColor: colors.input,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  selectDisabled: {
    backgroundColor: colors.input,
    opacity: 0.5,
  },
  selectError: {
    borderColor: colors.danger,
  },
  selectValid: {
    borderColor: colors.accent,
  },
  selectContent: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  selectText: {
    color: colors.textPrimary,
    flex: 1,
  },
  selectPlaceholder: {
    color: colors.placeholder,
  },
  helper: {
    marginLeft: spacing.xs,
  },
  errorText: {
    color: colors.danger,
  },
  hintText: {
    color: colors.textMuted,
  },
});
