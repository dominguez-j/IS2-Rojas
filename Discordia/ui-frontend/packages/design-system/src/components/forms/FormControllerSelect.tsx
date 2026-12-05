import {Control, Controller, FieldPath, FieldValues} from 'react-hook-form';

import {Select} from '../Select';

type Option = {label: string; value: string};

type ControlType<T extends FieldValues> = {
  control: Control<T>;
  name: FieldPath<T>;

  testID: string;
  label: string;
  hint: string;
  placeholder: string;
  options: Option[];
  editable: boolean;
};

export function FormControllerSelect<T extends FieldValues>(
  controlData: ControlType<T>,
) {
  return (
    <Controller
      control={controlData.control}
      name={controlData.name}
      render={({
        field: {onChange, onBlur, value},
        fieldState: {error, invalid, isTouched},
      }) => (
        <Select
          testID={controlData.testID}
          label={controlData.label}
          placeholder={controlData.placeholder}
          hint={controlData.hint}
          value={value}
          onValueChange={onChange}
          onBlur={onBlur}
          error={error?.message}
          isValid={!invalid && isTouched}
          editable={controlData.editable}
          options={controlData.options}
        />
      )}
    />
  );
}
