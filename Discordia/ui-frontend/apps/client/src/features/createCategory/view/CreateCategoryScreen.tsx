import {useCallback, useEffect} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormModal,
  Text,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {CreateCategoryRepository} from '../model/CreateCategoryRepository';
import {useCreateCategoryViewModel} from '../viewmodel/useCreateCategoryViewModel';
import {CreateCategoryForm} from './components/CreateCategoryForm';

export function CreateCategoryScreen({
  serverId,
  repository,
  onCreated,
  onCancel,
}: {
  serverId: string;
  repository: CreateCategoryRepository;
  onCreated?: () => void;
  onCancel?: () => void;
}) {
  const {submitError, setSubmitError} = useCreateCategoryViewModel();
  const {showToast} = useToast();

  const handleCreated = useCallback(() => {
    showToast({
      tone: 'success',
      message: '¡Categoría creada correctamente!',
      testID: 'create-category-success-toast',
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
        testID: 'create-category-submit-error',
        onDismiss: handleErrorDismiss,
      });
    }
  }, [handleErrorDismiss, showToast, submitError]);

  return (
    <>
      <FormModal
        closeLabel="Cerrar creación de categoría"
        onClose={onCancel}
        testID="create-category-modal">
        <CustomScroll
          testID="create-category-scroll"
          contentSized
          style={styles.scroll}
          contentContainerStyle={styles.scrollContent}
          keyboardShouldPersistTaps="handled">
          <View style={styles.formWrapper}>
            <Text variant="title">Crear una categoría</Text>
            <Text variant="subtitle" style={styles.subtitle}>
              Creá una categoría para agrupar los canales del servidor.
            </Text>

            <CreateCategoryForm
              serverId={serverId}
              repository={repository}
              onCreated={handleCreated}
              setSubmitError={setSubmitError}
              onCancel={onCancel}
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
