import {Control, Controller, FieldPath, FieldValues} from 'react-hook-form';

import {DropdownSelect, DropdownOption} from '../DropdownSelect';

type ControlType<T extends FieldValues> = {
  control: Control<T>;
  name: FieldPath<T>;

  testID: string;
  label: string;
  hint: string;
  placeholder: string;
  options: DropdownOption[];
  editable: boolean;
};

export function FormControllerDropdownSelect<T extends FieldValues>(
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
        <DropdownSelect
          testID={controlData.testID}
          label={controlData.label}
          placeholder={controlData.placeholder}
          hint={controlData.hint}
          value={value ?? ''}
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
