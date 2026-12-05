import {TextInputProps, View} from 'react-native';
import {FormControllerTextInput} from '../FormControllerTextInput';
import {Control, FieldPath, FieldValues} from 'react-hook-form';
import {PasswordStrengthMeter} from '../../PasswordStrengthMeter';
import type {PasswordStrength} from '../../PasswordStrengthMeter';

type FormControllerPasswordInputFieldProps<T extends FieldValues> = {
  control: Control<T>;
  name: FieldPath<T>;

  testID: string;
  label: string;
  hint: string;
  placeholder: string;
  editable: boolean;

  autocomplete?: TextInputProps['autoComplete'];
  /** Corta la escritura en el tope de la contraseña; sin contador visible. */
  maxLength?: TextInputProps['maxLength'];
  passwordStrengthMeter?: boolean;
  passwordStrength?: PasswordStrength;
  passwordStrenghMeterLabel?: string;
};

export function FormControllerPasswordInputField<T extends FieldValues>({
  control,
  name,
  testID,
  label,
  hint,
  placeholder,
  editable,
  autocomplete = 'off',
  maxLength,
  passwordStrengthMeter = false,
  passwordStrength,
  passwordStrenghMeterLabel,
}: FormControllerPasswordInputFieldProps<T>) {
  return (
    <View>
      <FormControllerTextInput
        control={control}
        name={name}
        testID={testID}
        label={label}
        hint={hint}
        placeholder={placeholder}
        editable={editable}
        autocomplete={autocomplete}
        maxLength={maxLength}
        secureTextEntry={true}
      />
      {passwordStrengthMeter ? (
        <PasswordStrengthMeter
          testID={`${testID}-password-strength-meter`}
          level={passwordStrength!}
          label={passwordStrenghMeterLabel!}
        />
      ) : null}
    </View>
  );
}
