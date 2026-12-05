export const colors = {
  background: '#0E0F13',
  card: '#1A1B23',
  input: '#14151B',
  accent: '#2DD4A8',
  accentText: '#0E0F13',
  danger: '#F2495C',
  dangerSurface: '#2A161C',
  success: '#3FB980',
  successSurface: '#13251E',
  warning: '#F5A524',
  pending: '#4B5364',
  textPrimary: '#FFFFFF',
  textMuted: '#8B93A5',
  placeholder: '#5B6472',
  divider: '#2A2C36',
  iconButtonHover: '#1D1F27',
  iconButtonPress: '#272A34',
  /** Velo sobre una imagen o avatar para mostrar una acción encima (p. ej. "Cambiar"). */
  overlay: 'rgba(0, 0, 0, 0.6)',
  /** `background` translúcido, para barras que flotan sobre contenido (p. ej. video). */
  backgroundTranslucent: 'rgba(14, 15, 19, 0.82)',
  button: {
    secondary: {
      background: {
        color: '#2D3442',
        effects: {
          backgroundHoverColor: '#363E4E',
          backgroundPressedColor: '#262C39',
        },
      },
      text: {
        color: '#98A2B3',
      },
    },
  },
} as const;

/** Sombras (`boxShadow`) de superficies que se elevan sobre el resto. */
export const shadows = {
  /** Elemento que se arrastra o un menú flotante. */
  raised: '0px 6px 10px rgba(0, 0, 0, 0.4)',
  /** Separación leve, p. ej. un avatar chico sobre una fila. */
  subtle: '0px 1px 2px rgba(0, 0, 0, 0.3)',
} as const;

export const spacing = {
  xs: 4,
  sm: 8,
  md: 16,
  lg: 24,
  xl: 32,
} as const;

export const radii = {
  sm: 4,
  md: 8,
} as const;

export const fontSizes = {
  label: 12,
  error: 12,
  hint: 12,
  body: 14,
  input: 15,
  brand: 20,
  subtitle: 14,
  title: 24,
  button: 16,
} as const;

export const fontWeights = {
  regular: '400' as const,
  medium: '600' as const,
  bold: '700' as const,
};

export const iconSize = {
  width: 24,
  height: 24,
};

export const minTouchTarget = 44;
