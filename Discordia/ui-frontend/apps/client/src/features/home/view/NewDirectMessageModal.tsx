import {useState} from 'react';
import {StyleSheet, View, useWindowDimensions} from 'react-native';

import {
  FormActions,
  FormModal,
  Text,
  TextField,
  spacing,
} from '@discordia/design-system';

type NewDirectMessageModalProps = {
  isSubmitting: boolean;
  error: string | null;
  onCancel: () => void;
  onSubmit: (username: string) => void;
  onClearError?: () => void;
};

export function NewDirectMessageModal({
  isSubmitting,
  error,
  onCancel,
  onSubmit,
  onClearError,
}: NewDirectMessageModalProps) {
  const {width} = useWindowDimensions();
  const compact = width < 560;
  const [username, setUsername] = useState('');
  const canSubmit = username.trim().length > 0;

  const submit = () => {
    if (!canSubmit || isSubmitting) return;
    onSubmit(username);
  };

  return (
    <FormModal
      compact={compact}
      closeLabel="Cerrar nuevo mensaje directo"
      onClose={onCancel}
      testID="new-dm-modal">
      <View style={styles.content}>
        <Text variant="title">Nuevo mensaje directo</Text>
        <Text variant="muted" style={styles.paragraph}>
          Escribí el nombre de usuario exacto de la persona.
        </Text>
        <TextField
          label="Nombre de usuario"
          placeholder="ej. fede"
          value={username}
          onChangeText={value => {
            setUsername(value);
            if (error) onClearError?.();
          }}
          onSubmitEditing={submit}
          hint="Si el usuario existe, se abre la conversación."
          error={error ?? undefined}
          maxLength={22}
          testID="new-dm-username"
        />
        <FormActions
          stacked={compact}
          onCancel={onCancel}
          onSubmit={submit}
          cancelTitle="Cancelar"
          submitTitle="Abrir conversación"
          submitTestID="new-dm-submit"
          isSubmitting={isSubmitting}
          submitDisabled={!canSubmit}
        />
      </View>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  content: {
    width: '100%',
    gap: spacing.md,
  },
  paragraph: {
    lineHeight: 20,
  },
});
