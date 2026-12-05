import {useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  colors,
  preserveFocusProps,
  radii,
  spacing,
  Text,
} from '@discordia/design-system';
import {statusOptions} from '../../model/profileStatus';

type StatusSelectorProps = {
  selectedStatus: string;
  onSelectStatus: (label: string) => void;
};

export function StatusSelector({
  selectedStatus,
  onSelectStatus,
}: StatusSelectorProps) {
  const [open, setOpen] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [hoveredOption, setHoveredOption] = useState<string | null>(null);

  const statusColor =
    statusOptions.find(option => option.label === selectedStatus)?.color ??
    colors.pending;

  return (
    <View style={[styles.wrap, open && styles.wrapRaised]}>
      <Text variant="label">Disponibilidad</Text>
      <View
        style={[styles.surface, (hovered || open) && styles.surfaceHighlighted]}
        testID="availability-field-surface">
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Cambiar disponibilidad"
          onPress={() => setOpen(!open)}
          onBlur={() => setOpen(false)}
          onHoverIn={() => setHovered(true)}
          onHoverOut={() => setHovered(false)}>
          <View style={styles.optionRow}>
            <View
              style={[styles.dot, {backgroundColor: statusColor}]}
              testID="selected-availability-dot"
            />
            <Text variant="body" style={styles.optionText}>
              {selectedStatus}
            </Text>
          </View>
        </Pressable>
        {open && (
          <View style={styles.selector} {...preserveFocusProps}>
            {statusOptions
              .filter(option => option.label !== selectedStatus)
              .map(option => (
                <Pressable
                  key={option.label}
                  accessibilityRole="button"
                  accessibilityLabel={`Disponibilidad ${option.label}`}
                  style={[
                    styles.option,
                    hoveredOption === option.label && styles.optionActive,
                  ]}
                  onPress={() => {
                    onSelectStatus(option.label);
                    setOpen(false);
                  }}
                  onHoverIn={() => setHoveredOption(option.label)}
                  onHoverOut={() => setHoveredOption(null)}>
                  <View style={styles.optionRow}>
                    <View
                      style={[styles.dot, {backgroundColor: option.color}]}
                      testID={`availability-dot-${option.label.toLowerCase().replace(/\s/g, '-')}`}
                    />
                    <Text
                      variant="body"
                      style={
                        hoveredOption === option.label
                          ? styles.optionTextActive
                          : styles.optionText
                      }>
                      {option.label}
                    </Text>
                  </View>
                </Pressable>
              ))}
          </View>
        )}
      </View>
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
  surface: {
    width: '100%',
    backgroundColor: colors.input,
    borderRadius: radii.md,
    padding: spacing.sm,
    gap: spacing.xs,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  surfaceHighlighted: {
    borderColor: colors.accent,
  },
  optionRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  dot: {
    width: 12,
    height: 12,
    borderRadius: 6,
  },
  optionText: {
    color: colors.textPrimary,
  },
  selector: {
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
  optionTextActive: {
    color: colors.accentText,
    fontWeight: '600',
  },
});
