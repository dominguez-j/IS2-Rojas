import {useCallback, useEffect, useState} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormActions,
  FormControllerTextInput,
  FormModal,
  Text,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {UpdateCategoryInput} from '../model/ServerRepository';
import {useEditCategoryForm} from '../viewmodel/useEditCategoryForm';

export function EditCategoryModal({
  category,
  onCancel,
  onSave,
  onSaved,
}: {
  category: {id: string; name: string} | null;
  onCancel: () => void;
  onSave: (input: UpdateCategoryInput) => Promise<void>;
  onSaved: () => void;
}) {
  const [submitError, setSubmitError] = useState<string | null>(null);
  const {showToast} = useToast();

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'edit-category-submit-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  const handleSave = useCallback(
    async (data: UpdateCategoryInput): Promise<void> => {
      setSubmitError(null);
      try {
        await onSave(data);
        showToast({
          tone: 'success',
          message: '¡Categoría actualizada correctamente!',
          testID: 'edit-category-success-toast',
        });
        onSaved?.();
      } catch {
        setSubmitError('No se pudo guardar la categoría. Intentá nuevamente.');
      }
    },
    [onSave, onSaved, showToast],
  );

  const {control, handleSubmit, isSubmitting, onSubmit} = useEditCategoryForm({
    defaultValues: {
      name: category?.name ?? '',
    },
    onSave: handleSave,
    onSaved: undefined,
  });

  if (!category) {
    return null;
  }

  return (
    <FormModal
      closeLabel="Cerrar edición de categoría"
      onClose={onCancel}
      testID="edit-category-modal">
      <CustomScroll
        contentSized
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <View style={styles.formWrapper}>
          <Text variant="title">Editar categoría</Text>
          <Text variant="subtitle" style={styles.subtitle}>
            Actualizá el nombre de la categoría.
          </Text>

          <FormControllerTextInput
            control={control}
            name="name"
            placeholder=""
            testID="text-input-name-edit-category-form"
            label="NOMBRE DE LA CATEGORÍA"
            hint="Campo obligatorio. Entre 1 y 30 caracteres."
            editable={!isSubmitting}
            autocomplete="off"
          />

          <FormActions
            onCancel={onCancel}
            onSubmit={handleSubmit(onSubmit)}
            cancelTitle="Cancelar"
            submitTitle="Guardar"
            submitTestID="edit-category-submit-button"
            isSubmitting={isSubmitting}
          />
        </View>
      </CustomScroll>
    </FormModal>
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
    marginBottom: spacing.sm,
    lineHeight: 20,
  },
});
