import {StyleSheet, Text as RNText} from 'react-native';
import type {TextProps as RNTextProps, TextStyle} from 'react-native';

import {colors, fontSizes, fontWeights} from '../tokens';

export type TextVariant =
  | 'title'
  | 'subtitle'
  | 'body'
  | 'muted'
  | 'label'
  | 'error'
  | 'hint'
  | 'success'
  | 'link'
  | 'button';

export type TextProps = RNTextProps & {
  variant?: TextVariant;
};

const variantStyles: Record<TextVariant, TextStyle> = {
  title: {
    color: colors.textPrimary,
    fontSize: fontSizes.title,
    fontWeight: fontWeights.bold,
  },
  subtitle: {
    color: colors.textMuted,
    fontSize: fontSizes.subtitle,
    marginTop: 4,
  },
  body: {
    color: colors.textPrimary,
    fontSize: fontSizes.body,
  },
  muted: {
    color: colors.textMuted,
    fontSize: fontSizes.body,
  },
  label: {
    color: colors.textMuted,
    fontSize: fontSizes.label,
    fontWeight: fontWeights.medium,
    letterSpacing: 0.5,
  },
  error: {
    color: colors.danger,
    fontSize: fontSizes.error,
  },
  hint: {
    color: colors.textMuted,
    fontSize: fontSizes.hint,
  },
  success: {
    color: colors.success,
    fontSize: fontSizes.hint,
  },
  link: {
    color: colors.accent,
    fontSize: fontSizes.body,
    fontWeight: fontWeights.bold,
  },
  button: {
    color: colors.accentText,
    fontSize: fontSizes.button,
    fontWeight: fontWeights.bold,
  },
};

export function Text({variant = 'body', style, ...rest}: TextProps) {
  return (
    <RNText style={[styles.base, variantStyles[variant], style]} {...rest} />
  );
}

const styles = StyleSheet.create({
  base: {
    color: colors.textPrimary,
  },
});
