import {useEffect, useReducer, useState} from 'react';
import type {ReactNode} from 'react';
import {StyleSheet, TextInput, View} from 'react-native';
import type {KeyboardTypeOptions, TextInputProps} from 'react-native';

import {colors, radii, spacing} from '../tokens';
import {InputFieldLabel} from './forms/inputField/InputFieldLabel';
import {ErrorInputFieldLabel} from './forms/inputField/ErrorInputFormLabel';
import {HintInputFieldLabel} from './forms/inputField/HintInputFormLabel';
import {InputFieldBorderColorReducer} from './forms/inputField/hooks/InputFieldBorderColorReducer';
import {textInputStyle} from './forms/inputField/textInputStyle';
import {InputPlaceholder} from './InputPlaceholder';
import {PressableIcon} from './icons/PressableIcon';

export type TextFieldProps = {
  label: string;
  placeholder: string;
  value: string;
  onChangeText: (text: string) => void;
  onBlur?: () => void;
  onSubmitEditing?: TextInputProps['onSubmitEditing'];
  /** Ayuda permanente: explica la regla antes de que la persona se equivoque. */
  hint?: string;
  error?: string;
  editable?: boolean;
  /**
   * Límite de caracteres: corta la escritura en el input y muestra el contador
   * `usados/máximo` junto al label (solo mientras hay texto en el campo).
   * En campos con `secureTextEntry` el contador se omite porque delataría la
   * longitud de la contraseña: ahí solo corta la escritura.
   */
  maxLength?: number;
  secureTextEntry?: boolean;
  keyboardType?: KeyboardTypeOptions;
  autoComplete?: TextInputProps['autoComplete'];
  textContentType?: TextInputProps['textContentType'];
  testID: string;
  /** Contenido extra debajo del campo (checklist de requisitos, barra de fuerza). */
  children?: ReactNode;
  multiline?: TextInputProps['multiline'];
  numberOfLines?: TextInputProps['numberOfLines'];
};

export function TextField({
  label,
  placeholder,
  value,
  onChangeText,
  onBlur,
  onSubmitEditing,
  hint,
  error,
  editable,
  maxLength,
  secureTextEntry,
  keyboardType,
  autoComplete,
  textContentType,
  testID,
  children,
  multiline,
  numberOfLines,
}: TextFieldProps) {
  const [isVisible, setIsVisible] = useState(false);
  const [isFocused, setIsFocused] = useState(false);
  const [viewBorderColor, dispatch] = useReducer(
    InputFieldBorderColorReducer,
    colors.divider,
  );
  const showToggle = secureTextEntry === true;
  const isHidden = secureTextEntry === true && !isVisible;

  useEffect(() => {
    dispatch({isFocused, hasError: !!error});
  }, [isFocused, error]);

  return (
    <View style={styles.field}>
      <InputFieldLabel
        value={value}
        label={label}
        maxInputLength={secureTextEntry ? undefined : maxLength}
        testID={`${testID}-label`}
      />

      <View style={[styles.inputShell, {borderColor: viewBorderColor}]}>
        <View style={styles.inputBox}>
          <TextInput
            testID={testID}
            accessibilityLabel={label}
            accessibilityHint={error ?? hint}
            style={[styles.input, textInputStyle]}
            placeholder={placeholder}
            placeholderTextColor="transparent"
            secureTextEntry={isHidden}
            keyboardType={keyboardType}
            autoCapitalize="none"
            autoCorrect={false}
            autoComplete={autoComplete}
            textContentType={textContentType}
            value={value}
            editable={editable}
            maxLength={maxLength}
            onChangeText={onChangeText}
            onSubmitEditing={onSubmitEditing}
            onFocus={() => setIsFocused(true)}
            onBlur={() => {
              setIsFocused(false);
              onBlur?.();
            }}
            multiline={multiline}
            numberOfLines={numberOfLines}
          />
          {value ? null : (
            <InputPlaceholder text={placeholder} style={styles.placeholder} />
          )}
        </View>
        {showToggle ? (
          <PressableIcon
            mainName="eye"
            altName="eyeSlashed"
            toggle={isVisible}
            mainTitle="Mostrar contraseña"
            altTitle="Ocultar contraseña"
            disabled={false}
            onPress={() => setIsVisible(current => !current)}
            hoverAnimated
            pressAnimated
          />
        ) : null}
      </View>

      {error ? (
        <ErrorInputFieldLabel error={error} />
      ) : hint ? (
        <HintInputFieldLabel hint={hint} testID={testID} />
      ) : null}

      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  field: {
    gap: spacing.sm,
    marginBottom: spacing.md,
  },
  inputShell: {
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    flexDirection: 'row',
    alignItems: 'center',
  },
  inputBox: {
    flex: 1,
    minWidth: 0,
    position: 'relative',
  },
  input: {
    flex: 1,
    minWidth: 0,
    borderWidth: 0,
    borderColor: 'transparent',
    outlineWidth: 0,
    outlineColor: 'transparent',
    paddingHorizontal: spacing.md,
    paddingVertical: 14,
    color: colors.textPrimary,
    fontSize: 15,
  },
  placeholder: {
    left: spacing.md,
    right: spacing.md,
    top: 14,
    fontSize: 15,
  },
});
