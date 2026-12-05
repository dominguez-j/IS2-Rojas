import {Text} from '../../Text';

export type HintInputFieldLabelProps = {
  hint: string;
  testID: string;
};

export function HintInputFieldLabel({hint, testID}: HintInputFieldLabelProps) {
  return (
    <Text variant="hint" testID={`${testID}-hint`}>
      {hint}
    </Text>
  );
}
