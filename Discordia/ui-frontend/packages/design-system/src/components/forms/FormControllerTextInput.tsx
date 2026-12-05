import {Control, Controller, FieldPath, FieldValues} from 'react-hook-form';
import {TextInputProps} from 'react-native';

import {TextField} from '../TextField';

type ControlType<T extends FieldValues> = {
  control: Control<T>;
  name: FieldPath<T>;

  testID: string;
  label: string;
  hint: string;
  placeholder: string;
  editable: boolean;
  autocomplete: TextInputProps['autoComplete'];
  onSubmitEditing?: TextInputProps['onSubmitEditing'];
  /** Corta la escritura al límite del contrato y muestra el contador junto al label. */
  maxLength?: TextInputProps['maxLength'];

  secureTextEntry?: boolean;
  keyboardType?: TextInputProps['keyboardType'];
  multiline?: TextInputProps['multiline'];
  numberOfLines?: TextInputProps['numberOfLines'];
};

export function FormControllerTextInput<T extends FieldValues>(
  controlData: ControlType<T>,
) {
  const {multiline, numberOfLines, ...rest} = controlData;
  return (
    <Controller
      control={rest.control}
      name={rest.name}
      render={({field: {onChange, onBlur, value}, fieldState: {error}}) => (
        <TextField
          testID={rest.testID}
          label={rest.label}
          placeholder={rest.placeholder}
          hint={rest.hint}
          value={value}
          onChangeText={onChange}
          onSubmitEditing={rest.onSubmitEditing}
          onBlur={onBlur}
          error={error?.message}
          editable={rest.editable}
          autoComplete={rest.autocomplete}
          maxLength={rest.maxLength}
          secureTextEntry={rest.secureTextEntry ?? false}
          keyboardType={rest.keyboardType}
          multiline={multiline}
          numberOfLines={numberOfLines}
        />
      )}
    />
  );
}
