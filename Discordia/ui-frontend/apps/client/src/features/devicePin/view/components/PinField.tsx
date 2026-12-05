import type {Control, FieldPath, FieldValues} from 'react-hook-form';

import {PIN_MAX_LENGTH} from '@discordia/contracts';
import {FormControllerTextInput} from '@discordia/design-system';

export function PinField<T extends FieldValues>({
  control,
  name,
  label,
  testID,
  editable,
}: {
  control: Control<T>;
  name: FieldPath<T>;
  label: string;
  testID: string;
  editable: boolean;
}) {
  return (
    <FormControllerTextInput
      control={control}
      name={name}
      label={label}
      testID={testID}
      placeholder="••••••"
      hint={`Entre 6 y ${PIN_MAX_LENGTH} números.`}
      editable={editable}
      autocomplete="off"
      keyboardType="number-pad"
      maxLength={PIN_MAX_LENGTH}
      secureTextEntry
    />
  );
}
