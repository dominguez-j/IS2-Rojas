import {useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {colors, minTouchTarget, radii, spacing} from '../tokens';
import {Icon} from '../components/icons/Icon';
import type {IconName} from '../components/icons/IconsMap';
import {Text as DSText} from '../components/Text';

export type DropdownOption = {
  label: string;
  value: string;
  icon?: IconName;
  iconColor?: string;
};

type DropdownSelectProps = {
  testID: string;
  label: string;
  placeholder: string;
  hint?: string;
  value: string;
  onValueChange: (value: string) => void;
  onBlur: () => void;
  error?: string;
  isValid?: boolean;
  editable: boolean;
  options: DropdownOption[];
};

export function DropdownSelect({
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
}: DropdownSelectProps) {
  const [open, setOpen] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [hoveredOption, setHoveredOption] = useState<string | null>(null);

  const selectedOption = options.find(opt => opt.value === value);

  return (
    <View style={[styles.wrap, open && styles.wrapRaised]} testID={testID}>
      <DSText variant="label" style={styles.label}>
        {label}
      </DSText>
      <View
        style={[
          styles.surface,
          (hovered || open) && styles.surfaceHighlighted,
          error ? styles.surfaceError : isValid ? styles.surfaceValid : null,
        ]}>
        <Pressable
          accessibilityRole="combobox"
          accessibilityLabel={label}
          accessibilityValue={{text: selectedOption?.label ?? placeholder}}
          onPress={editable ? () => setOpen(!open) : undefined}
          onBlur={onBlur}
          onHoverIn={() => setHovered(true)}
          onHoverOut={() => setHovered(false)}
          disabled={!editable}
          style={styles.trigger}>
          <View style={styles.triggerContent}>
            <DSText
              variant="body"
              style={[
                styles.triggerText,
                !selectedOption ? styles.triggerPlaceholder : null,
              ]}>
              {selectedOption?.label ?? placeholder}
            </DSText>
            <Icon
              name={open ? 'expandMore' : 'chevronRight'}
              color={editable ? colors.textMuted : colors.placeholder}
              width={20}
              height={20}
            />
          </View>
        </Pressable>
        {open && (
          <View style={styles.dropdown}>
            {options.map(option => (
              <Pressable
                key={option.value}
                accessibilityRole="menuitem"
                accessibilityLabel={option.label}
                accessibilityState={{selected: option.value === value}}
                style={[
                  styles.option,
                  hoveredOption === option.value && styles.optionActive,
                ]}
                onPress={() => {
                  onValueChange(option.value);
                  setOpen(false);
                }}
                onHoverIn={() => setHoveredOption(option.value)}
                onHoverOut={() => setHoveredOption(null)}>
                <View style={styles.optionRow}>
                  {option.icon ? (
                    <Icon
                      name={option.icon}
                      color={option.iconColor ?? colors.textMuted}
                      width={18}
                      height={18}
                    />
                  ) : null}
                  <DSText
                    variant="body"
                    style={
                      hoveredOption === option.value
                        ? styles.optionTextActive
                        : styles.optionText
                    }>
                    {option.label}
                  </DSText>
                </View>
              </Pressable>
            ))}
          </View>
        )}
      </View>
      {/* Ternario y no `&&`: con hint="" la expresión evaluaría a '' y React
          montaría un text node vacío dentro del View (RNW lo rechaza). */}
      {error || hint ? (
        <DSText
          variant="label"
          style={[styles.helper, error ? styles.errorText : styles.hintText]}>
          {error || hint}
        </DSText>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {
    width: '100%',
    gap: spacing.xs,
  },
  wrapRaised: {
    zIndex: 12,
    elevation: 12,
  },
  label: {
    color: colors.textMuted,
  },
  surface: {
    width: '100%',
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.divider,
  },
  surfaceHighlighted: {
    borderColor: colors.accent,
  },
  surfaceError: {
    borderColor: colors.danger,
  },
  surfaceValid: {
    borderColor: colors.accent,
  },
  trigger: {
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.md,
  },
  triggerContent: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  triggerText: {
    color: colors.textPrimary,
    flex: 1,
  },
  triggerPlaceholder: {
    color: colors.placeholder,
  },
  // Panel flotante anclado dentro de la surface y abierto hacia arriba: la
  // misma estructura que el selector de disponibilidad del perfil
  // (StatusSelector). Anclado en la surface gana la altura del label de aire,
  // con opciones compactas entra entero en los modales con scroll y no se
  // recorta como estaba cortado antes.
  dropdown: {
    position: 'absolute',
    bottom: '100%',
    left: 0,
    right: 0,
    marginBottom: spacing.xs,
    gap: spacing.xs,
    padding: spacing.xs,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
  },
  option: {
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
  },
  optionActive: {
    backgroundColor: colors.accent,
  },
  optionRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  optionText: {
    color: colors.textPrimary,
    flex: 1,
  },
  optionTextActive: {
    color: colors.accentText,
    fontWeight: '600',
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
