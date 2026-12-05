import {StyleSheet, View} from 'react-native';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  CustomScroll,
  FormActions,
  FormControllerTextInput,
  FormModal,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import type {Role} from '../../model/RoleModel';
import type {
  CreateRoleInput,
  UpdateRoleInput,
} from '../../model/RoleRepository';
import {useRoleForm} from '../../viewmodel/useRoleForm';

const NAME_MAX_LENGTH = 30;
const COLOR_MAX_LENGTH = 7;
const HEX_COLOR_REGEX = /^#[0-9A-Fa-f]{6}$/;

/**
 * Componente que muestra una vista previa del color junto al input.
 * El color se valida con regex y la vista previa se actualiza en tiempo real.
 */
function ColorInputWithPreview({
  control,
  name,
  testID,
  label,
  placeholder,
  hint,
  editable,
  maxLength,
  value,
}: {
  control: any;
  name: string;
  testID: string;
  label: string;
  placeholder: string;
  hint: string;
  editable: boolean;
  maxLength: number;
  value?: string;
}) {
  const previewColor = value && HEX_COLOR_REGEX.test(value) ? value : null;

  return (
    <View style={styles.colorInputWrapper}>
      <FormControllerTextInput
        control={control}
        name={name}
        testID={testID}
        label={label}
        placeholder={placeholder}
        hint={hint}
        editable={editable}
        autocomplete="off"
        maxLength={maxLength}
      />
      <View
        style={[
          styles.colorPreview,
          previewColor ? {backgroundColor: previewColor} : {},
        ]}
        testID={`${testID}-preview`}
        accessibilityLabel={
          previewColor
            ? `Vista previa del color ${previewColor}`
            : 'Sin color válido'
        }
      />
    </View>
  );
}

/**
 * Modal de alta y edición de un rol.
 *
 * Son dos formularios y no uno con `position` opcional: al crear, la posición la
 * calcula el backend (el rol nuevo queda al final), y al editar el campo es
 * obligatorio porque el backend valida `>= 0` si viene.
 */
export function RoleFormModal({
  role,
  isSubmitting,
  onCreate,
  onUpdate,
  onCancel,
}: {
  /** `null` para crear; el rol a editar cuando viene definido. */
  role: Role | null;
  isSubmitting: boolean;
  onCreate: (input: CreateRoleInput) => Promise<boolean>;
  onUpdate: (roleId: number, input: UpdateRoleInput) => Promise<boolean>;
  onCancel: () => void;
}) {
  return (
    <FormModal
      closeLabel={role ? 'Cerrar edición de rol' : 'Cerrar creación de rol'}
      onClose={onCancel}
      testID={role ? 'edit-role-modal' : 'create-role-modal'}>
      <CustomScroll
        testID={`${role ? 'edit' : 'create'}-role-modal-scroll`}
        contentSized
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <View style={styles.wrapper}>
          <Text variant="title">{role ? 'Editar rol' : 'Crear un rol'}</Text>
          <Text variant="subtitle" style={styles.subtitle}>
            {role
              ? 'Los cambios se guardan al confirmar.'
              : 'El color se escribe en hexadecimal, por ejemplo #5B6EF5.'}
          </Text>
          {role ? (
            <EditRoleFields
              // El formulario de edición toma sus valores iniciales del rol, y
              // react-hook-form los lee solo al montar: sin esta `key`, editar
              // otro rol dejaría el formulario con los valores del anterior.
              key={`edit-role-${role.roleId}`}
              role={role}
              isSubmitting={isSubmitting}
              onUpdate={onUpdate}
              onCancel={onCancel}
            />
          ) : (
            <CreateRoleFields
              isSubmitting={isSubmitting}
              onCreate={onCreate}
              onCancel={onCancel}
            />
          )}
        </View>
      </CustomScroll>
    </FormModal>
  );
}

function CreateRoleFields({
  isSubmitting,
  onCreate,
  onCancel,
}: {
  isSubmitting: boolean;
  onCreate: (input: CreateRoleInput) => Promise<boolean>;
  onCancel: () => void;
}) {
  const {create, submitCreate, watchCreate} = useRoleForm({
    role: null,
    onCreate,
    onUpdate: async () => false,
  });

  const colorValue = watchCreate('color');

  return (
    <Animated.View entering={FadeInDown.duration(400)} style={styles.fields}>
      <FormControllerTextInput
        control={create.control}
        name="name"
        testID="text-input-name-create-role-form"
        label="Nombre"
        placeholder="Moderador"
        hint="Hasta 30 caracteres"
        editable={!isSubmitting}
        autocomplete="off"
        maxLength={NAME_MAX_LENGTH}
      />
      <ColorInputWithPreview
        control={create.control}
        name="color"
        testID="text-input-color-create-role-form"
        label="Color"
        placeholder="#5B6EF5"
        hint="Seis dígitos hexadecimales, con #"
        editable={!isSubmitting}
        maxLength={COLOR_MAX_LENGTH}
        value={colorValue}
      />
      <FormActions
        onCancel={onCancel}
        onSubmit={() => void submitCreate()}
        submitTitle="Crear rol"
        submitTestID="create-role-submit-button"
        isSubmitting={isSubmitting}
      />
    </Animated.View>
  );
}

function EditRoleFields({
  role,
  isSubmitting,
  onUpdate,
  onCancel,
}: {
  role: Role;
  isSubmitting: boolean;
  onUpdate: (roleId: number, input: UpdateRoleInput) => Promise<boolean>;
  onCancel: () => void;
}) {
  const isEveryone = role.name === '@everyone' && role.position === 0;
  const {edit, submitEdit, watchEdit} = useRoleForm({
    role,
    onCreate: async () => false,
    onUpdate,
  });

  const colorValue = watchEdit('color');

  return (
    <Animated.View entering={FadeInDown.duration(400)} style={styles.fields}>
      <FormControllerTextInput
        control={edit.control}
        name="name"
        testID="text-input-name-edit-role-form"
        label="Nombre"
        placeholder={role.name}
        hint={
          isEveryone
            ? 'El nombre @everyone no se puede cambiar'
            : 'Hasta 30 caracteres'
        }
        editable={!isSubmitting && !isEveryone}
        autocomplete="off"
        maxLength={NAME_MAX_LENGTH}
      />
      <ColorInputWithPreview
        control={edit.control}
        name="color"
        testID="text-input-color-edit-role-form"
        label="Color"
        placeholder={role.color}
        hint={
          isEveryone
            ? 'El color del rol @everyone no se puede cambiar'
            : 'Seis dígitos hexadecimales, con #'
        }
        editable={!isSubmitting && !isEveryone}
        maxLength={COLOR_MAX_LENGTH}
        value={colorValue}
      />
      {!isEveryone && (
        <FormControllerTextInput
          control={edit.control}
          name="position"
          testID="text-input-position-edit-role-form"
          label="Posición"
          placeholder={String(role.position)}
          hint="Ordena la lista; hoy no define permisos"
          editable={!isSubmitting}
          autocomplete="off"
          keyboardType="number-pad"
        />
      )}
      <FormActions
        onCancel={onCancel}
        onSubmit={() => void submitEdit()}
        submitTitle="Guardar cambios"
        submitTestID="edit-role-submit-button"
        isSubmitting={isSubmitting}
      />
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  scrollContent: {
    flexGrow: 0,
  },
  scroll: {
    flexShrink: 1,
  },
  wrapper: {
    width: '100%',
    gap: spacing.md,
  },
  subtitle: {
    marginBottom: spacing.md,
    lineHeight: 20,
  },
  fields: {
    gap: spacing.md,
  },
  colorInputWrapper: {
    position: 'relative',
  },
  colorPreview: {
    position: 'absolute',
    right: spacing.sm,
    top: 40, // approx label + input height
    width: 28,
    height: 28,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.input,
  },
});
