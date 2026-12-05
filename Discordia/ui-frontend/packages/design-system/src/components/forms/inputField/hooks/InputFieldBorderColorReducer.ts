import {colors} from '../../../../tokens';

type InputFieldBorderColor =
  typeof colors.divider | typeof colors.accent | typeof colors.danger;

export type InputFieldAction = {
  isFocused: boolean;
  hasError: boolean;
};

export type InputFieldState = InputFieldBorderColor;

/**
 * Borde del input: rojo mientras tiene error (se mantiene sin foco para que el
 * problema no desaparezca de la vista), acento solo mientras tiene el foco y
 * gris en reposo. Un campo validado no se marca con verde: al hacer click
 * afuera el borde tiene que volver a gris.
 */
export function InputFieldBorderColorReducer(
  _: InputFieldState,
  action: InputFieldAction,
) {
  if (action.hasError) return colors.danger;
  if (action.isFocused) return colors.accent;
  return colors.divider;
}
