import {useCallback, useEffect} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormModal,
  Text,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {CreateChannelRepository} from '../model/CreateChannelRepository';
import {useCreateChannelViewModel} from '../viewmodel/useCreateChannelViewModel';
import {CreateChannelForm} from './components/CreateChannelForm';

export function CreateChannelScreen({
  serverId,
  repository,
  initialType = 'TEXT',
  categoryId,
  onCreated,
  onCancel,
}: {
  serverId: string;
  repository: CreateChannelRepository;
  initialType?: 'TEXT' | 'VOICE';
  categoryId?: string;
  onCreated?: () => void;
  onCancel?: () => void;
}) {
  const {submitError, setSubmitError} = useCreateChannelViewModel();
  const {showToast} = useToast();

  const handleCreated = useCallback(() => {
    showToast({
      tone: 'success',
      message: '¡Canal creado correctamente!',
      testID: 'create-channel-success-toast',
    });
    onCreated?.();
  }, [onCreated, showToast]);

  const handleErrorDismiss = useCallback(() => {
    setSubmitError(null);
  }, [setSubmitError]);

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'create-channel-submit-error',
        onDismiss: handleErrorDismiss,
      });
    }
  }, [handleErrorDismiss, showToast, submitError]);

  return (
    <>
      <FormModal
        closeLabel="Cerrar creación de canal"
        onClose={onCancel}
        testID="create-channel-modal">
        <CustomScroll
          testID="create-channel-scroll"
          contentSized
          style={styles.scroll}
          contentContainerStyle={styles.scrollContent}
          keyboardShouldPersistTaps="handled">
          <View style={styles.formWrapper}>
            <Text variant="title">Crear un canal</Text>
            <Text variant="subtitle" style={styles.subtitle}>
              Creá un canal para organizar la conversación.
            </Text>

            <CreateChannelForm
              serverId={serverId}
              repository={repository}
              onCreated={handleCreated}
              setSubmitError={setSubmitError}
              onCancel={onCancel}
              initialType={initialType}
              categoryId={categoryId}
            />
          </View>
        </CustomScroll>
      </FormModal>
    </>
  );
}

const styles = StyleSheet.create({
  scrollContent: {
    flexGrow: 0,
  },
  scroll: {
    flexShrink: 1,
  },
  formWrapper: {
    width: '100%',
    gap: spacing.md,
  },
  subtitle: {
    marginBottom: spacing.md,
    lineHeight: 20,
  },
});
