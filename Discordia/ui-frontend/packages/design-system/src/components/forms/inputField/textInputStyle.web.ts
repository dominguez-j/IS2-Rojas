import type {CSSProperties} from 'react';

import {colors, radii} from '../../../tokens';

export const textInputStyle = {
  outlineStyle: 'none',
  borderRadius: radii.md,
  boxShadow: `0 0 0 1000px ${colors.input} inset`,
  colorScheme: 'dark',
  caretColor: colors.textPrimary,
} satisfies CSSProperties;
