import {StyleSheet, View} from 'react-native';
import {PrimaryButton} from '../PrimaryButton';
import {spacing} from '../../tokens';
import {SecondaryButton} from '../SecondaryButton';

type FormActionsProps = {
  onCancel?: () => void;
  onSubmit: () => void;
  cancelable?: boolean;
  cancelTitle?: string;
  submitTitle: string;
  submitTestID: string;
  isSubmitting?: boolean;
  /** Deshabilita el submit explícitamente (p. ej. formulario inválido). */
  submitDisabled?: boolean;
  /** Apila los botones cuando el formulario no tiene ancho suficiente. */
  stacked?: boolean;
};

export function FormActions({
  onCancel,
  onSubmit,
  cancelable = true,
  cancelTitle,
  submitTitle,
  submitTestID,
  isSubmitting = false,
  submitDisabled = false,
  stacked = false,
}: FormActionsProps) {
  return (
    <View style={stacked ? [styles.actions, styles.stacked] : styles.actions}>
      {cancelable ? (
        <View
          style={
            stacked
              ? [styles.buttonWrapper, styles.stackedButton]
              : styles.buttonWrapper
          }>
          <SecondaryButton
            title={cancelTitle!}
            onPress={onCancel}
            disabled={isSubmitting}
          />
        </View>
      ) : null}
      <View
        style={
          stacked
            ? [styles.buttonWrapper, styles.stackedButton]
            : styles.buttonWrapper
        }>
        <PrimaryButton
          testID={submitTestID}
          title={submitTitle}
          onPress={onSubmit}
          disabled={isSubmitting || submitDisabled}
          loading={isSubmitting}
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  actions: {
    flexDirection: 'row',
    alignItems: 'stretch',
    gap: spacing.md,
  },
  stacked: {flexDirection: 'column-reverse', gap: 0},
  stackedButton: {flex: 0, width: '100%'},
  buttonWrapper: {
    flex: 1,
  },
});
