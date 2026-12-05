import {Pressable, StyleSheet, View, type ViewStyle} from 'react-native';

import {colors, spacing} from '@discordia/design-system';
import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';

type ColorPickerProps = {
  color?: string;
  onColorChange?: (color: string) => void;
  style?: ViewStyle;
};

const hues = [0, 30, 60, 90, 120, 150, 180, 210, 240, 270, 300, 330];
const shades = [0.35, 0.5, 0.65, 0.8, 0.95];

function hsvToHex(hue: number, saturation: number, value: number): string {
  const chroma = value * saturation;
  const secondary = chroma * (1 - Math.abs(((hue / 60) % 2) - 1));
  const match =
    hue < 60
      ? [chroma, secondary, 0]
      : hue < 120
        ? [secondary, chroma, 0]
        : hue < 180
          ? [0, chroma, secondary]
          : hue < 240
            ? [0, secondary, chroma]
            : hue < 300
              ? [secondary, 0, chroma]
              : [chroma, 0, secondary];
  const offset = value - chroma;
  return `#${match
    .map(channel =>
      Math.round((channel + offset) * 255)
        .toString(16)
        .padStart(2, '0'),
    )
    .join('')
    .toUpperCase()}`;
}

const palette = shades.map(shade => hues.map(hue => hsvToHex(hue, 0.8, shade)));

/** Paleta visual compartida por web y mobile, sin controles nativos de apariencia variable. */
export function ColorPicker({
  color = DEFAULT_AVATAR_FALLBACK_COLOR,
  onColorChange,
  style,
}: ColorPickerProps) {
  return (
    <View style={[styles.picker, style]} accessibilityLabel="Seleccionar color">
      {palette.map((row, rowIndex) => (
        <View key={rowIndex} style={styles.row}>
          {row.map(choice => (
            <Pressable
              key={choice}
              accessibilityRole="button"
              accessibilityLabel={`Elegir color ${choice}`}
              accessibilityState={{selected: color.toUpperCase() === choice}}
              onPress={() => onColorChange?.(choice)}
              style={[
                styles.swatch,
                {backgroundColor: choice},
                color.toUpperCase() === choice && styles.selected,
              ]}
            />
          ))}
        </View>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  picker: {gap: spacing.xs, justifyContent: 'center'},
  row: {flexDirection: 'row', gap: spacing.xs},
  swatch: {flex: 1, aspectRatio: 1, borderRadius: 6},
  selected: {borderWidth: 2, borderColor: colors.textPrimary},
});
