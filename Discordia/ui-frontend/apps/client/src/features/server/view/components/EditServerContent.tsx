import {useState, useCallback, useMemo} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';
import type {GestureResponderEvent} from 'react-native';

import {
  FormControllerTextInput,
  FormActions,
  CustomScroll,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';
import type {PickedAvatarImage} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

import type {ServerDetail} from '../../model/ServerModel';
import type {EditServerInput} from '../../model/EditServerForm';
import type {Role} from '../../../roles/model/RoleModel';
import {useEditServerForm} from '../../viewmodel/useEditServerForm';
import {ServerAvatarPicker} from './ServerAvatarPicker';
import {AvatarCropEditor} from '../../../profile/view/components/AvatarCropEditor';
import {pickServerIconImage} from '../../../serverIcons/model/pickServerIconImage';
import type {
  ServerIcon,
  ServerIconChange,
} from '../../../serverIcons/model/ServerIconModel';

type EditServerContentProps = {
  server: ServerDetail;
  isSaving: boolean;
  onSave: (input: EditServerInput) => Promise<boolean>;
  /** Roles del servidor para elegir el rol por defecto de nuevos miembros. */
  roles?: Role[];
  /** Ícono vigente, con el original firmado para poder recortarlo. */
  icon?: ServerIcon | null;
  testID?: string;
};

/** Cambio del ícono elegido en pantalla, que se aplica recién al guardar. */
type IconDraft =
  | {kind: 'upload'; image: PickedAvatarImage; crop: AvatarCrop}
  | {kind: 'crop'; crop: AvatarCrop}
  | {kind: 'remove'};

type CropEditorState = {
  uri: string;
  crop: AvatarCrop;
  image: PickedAvatarImage | null;
};

function toIconChange(
  draft: IconDraft | null,
  icon: ServerIcon | null,
): ServerIconChange | undefined {
  if (!draft) return undefined;
  if (draft.kind === 'upload') {
    return {
      kind: 'upload',
      image: {
        mimeType: draft.image.mimeType,
        blob: draft.image.blob,
        crop: draft.crop,
      },
    };
  }
  if (!icon) return undefined;
  return draft.kind === 'crop'
    ? {kind: 'crop', uploadId: icon.uploadId, crop: draft.crop}
    : {kind: 'remove'};
}

/**
 * `@everyone` es el rol por defecto de fábrica y el único que no se puede elegir
 * como rol extra: lo recibe todo miembro al entrar, así que volver a configurarlo
 * no agregaría nada.
 */
function isEveryoneRole(role: Role): boolean {
  return role.name === '@everyone' && role.position === 0;
}

export function EditServerContent({
  server,
  isSaving,
  onSave,
  roles = [],
  icon = null,
  testID,
}: EditServerContentProps) {
  const [iconDraft, setIconDraft] = useState<IconDraft | null>(null);
  const [cropEditor, setCropEditor] = useState<CropEditorState | null>(null);
  const [photoError, setPhotoError] = useState<string | null>(null);
  // Un ícono nuevo (guardado o aprobado más tarde) reemplaza el borrador, en el render.
  const [draftBase, setDraftBase] = useState<ServerIcon | null>(icon);
  if (draftBase !== icon) {
    setDraftBase(icon);
    setIconDraft(null);
  }
  const [submitError, setSubmitError] = useState<string | null>(null);

  const {control, handleSubmit, isSubmitting, reset} = useEditServerForm({
    defaultValues: {
      name: server.name,
      description: server.description ?? '',
    },
    onSave: async (input: EditServerInput) => {
      return onSave(input);
    },
  });
  const [defaultRoleId, setDefaultRoleId] = useState<number | null>(
    server.defaultRoleId ?? null,
  );
  const selectableRoles = useMemo(
    () => roles.filter(role => !isEveryoneRole(role)),
    [roles],
  );

  // El servidor siempre tiene rol por defecto: `@everyone`, que es lo que se
  // guarda mientras no se configure un rol extra. `@everyone` no aparece en la
  // lista de elegibles, así que el rol guardado que no aparece en ella se muestra
  // como tal y al guardar se manda `0` para volver a él.
  const selectedRoleId =
    defaultRoleId !== null &&
    selectableRoles.some(role => role.roleId === defaultRoleId)
      ? defaultRoleId
      : null;

  const handleCancel = useCallback(() => {
    // Reset form to original server values
    reset({
      name: server.name,
      description: server.description ?? '',
    });
    setDefaultRoleId(server.defaultRoleId ?? null);
    setIconDraft(null);
    setPhotoError(null);
    setSubmitError(null);
  }, [reset, server]);

  const handlePickPhoto = async () => {
    setPhotoError(null);
    const pick = await pickServerIconImage();
    if (pick.status === 'picked') {
      setCropEditor({uri: pick.image.uri, image: pick.image, crop: pick.crop});
    } else if (pick.status === 'error') {
      setPhotoError(pick.message);
    }
  };

  const handleRemovePhoto = () => {
    setIconDraft(icon ? {kind: 'remove'} : null);
    setPhotoError(null);
  };

  // Lo que se ve en el picker: el borrador si lo hay, si no el ícono vigente.
  const displayed: {uri: string | null; crop: AvatarCrop | null} =
    iconDraft?.kind === 'upload'
      ? {uri: iconDraft.image.uri, crop: iconDraft.crop}
      : iconDraft?.kind === 'remove' || !icon
        ? {uri: null, crop: null}
        : {
            uri: icon.imageUrl ?? icon.thumbnailUrl,
            crop: iconDraft?.kind === 'crop' ? iconDraft.crop : icon.crop,
          };

  const handleEditCrop = () => {
    if (iconDraft?.kind === 'upload') {
      setCropEditor({
        uri: iconDraft.image.uri,
        image: iconDraft.image,
        crop: iconDraft.crop,
      });
    } else if (displayed.uri && displayed.crop && icon?.imageUrl) {
      setCropEditor({uri: icon.imageUrl, image: null, crop: displayed.crop});
    }
  };

  const handleConfirmCrop = (crop: AvatarCrop) => {
    if (cropEditor?.image) {
      setIconDraft({kind: 'upload', image: cropEditor.image, crop});
    } else {
      setIconDraft({kind: 'crop', crop});
    }
    setCropEditor(null);
  };

  const onSubmitWithPhoto = handleSubmit(async data => {
    setSubmitError(null);
    try {
      const saved = await onSave({
        name: data.name,
        description: data.description ?? '',
        iconChange: toIconChange(iconDraft, icon),
        // El backend usa `0` para "volver al rol por defecto de fábrica" (@everyone);
        // `null` significaría "no cambiar", por eso se manda 0 cuando no hay rol
        // extra elegido.
        defaultRoleId: selectedRoleId ?? 0,
      });
      if (!saved) {
        setSubmitError('No se pudo guardar el servidor. Intentá nuevamente.');
      }
    } catch {
      setSubmitError('No se pudo guardar el servidor. Intentá nuevamente.');
    }
  });

  // En web, presionar el contenedor burbujea desde los inputs y el blur los
  // desenfocaba: había que mantener apretado para escribir. El blur solo se
  // aplica cuando el press NO cae sobre un input/textarea (click en el fondo).
  const handleContainerPress = (event?: GestureResponderEvent) => {
    const target = event?.target as HTMLElement | undefined;
    if (
      target &&
      (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA')
    ) {
      return;
    }
    if (typeof document !== 'undefined') {
      (document.activeElement as HTMLElement | null)?.blur?.();
    }
  };

  const hasCustomPhoto = displayed.uri !== null;
  const canEditCrop =
    iconDraft?.kind === 'upload' || (hasCustomPhoto && Boolean(icon?.imageUrl));

  return (
    <Pressable
      style={styles.contentInner}
      testID={testID}
      onPressIn={handleContainerPress}>
      <CustomScroll
        testID="settings-edit-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Editar servidor
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Actualizá el nombre, la descripción y el ícono de tu servidor.
        </Text>

        <View style={styles.photoSection}>
          <ServerAvatarPicker
            username={server.name}
            avatarUri={displayed.uri}
            crop={displayed.crop}
            stateColor={colors.success}
            hasCustomPhoto={hasCustomPhoto}
            avatarError={photoError}
            onPickImage={handlePickPhoto}
            onEditCrop={canEditCrop ? handleEditCrop : undefined}
            onRemoveAvatar={handleRemovePhoto}
            onAvatarError={setPhotoError}
          />
        </View>

        <View style={styles.formGroup}>
          <FormControllerTextInput
            control={control}
            name="name"
            testID="text-input-name-edit-server"
            label="Nombre del servidor"
            placeholder={server.name}
            hint="Campo obligatorio. Entre 1 y 100 caracteres."
            editable={!isSaving}
            autocomplete="off"
            maxLength={100}
          />
          <FormControllerTextInput
            control={control}
            name="description"
            testID="text-input-description-edit-server"
            label="Descripción"
            placeholder={server.description ?? ''}
            hint="Campo opcional. No más de 1024 caracteres."
            editable={!isSaving}
            autocomplete="off"
            multiline
            numberOfLines={3}
            maxLength={1024}
          />
        </View>

        {/* Se muestra siempre: sin roles extra, @everyone queda como única opción. */}
        <View style={styles.defaultRoleGroup}>
          <Text variant="label" style={styles.defaultRoleLabel}>
            ROL POR DEFECTO
          </Text>
          <Text variant="muted" style={styles.defaultRoleHint}>
            Todo miembro nuevo recibe @everyone. Elegí además el rol extra que
            van a tener al entrar.
          </Text>
          <View style={styles.roleChips}>
            <Pressable
              testID="default-role-option-none"
              accessibilityRole="button"
              accessibilityState={{selected: selectedRoleId === null}}
              style={[
                styles.roleChip,
                selectedRoleId === null ? styles.roleChipSelected : null,
              ]}
              onPress={() => setDefaultRoleId(null)}>
              <Text
                variant="label"
                style={
                  selectedRoleId === null
                    ? styles.roleChipTextSelected
                    : undefined
                }>
                @everyone
              </Text>
            </Pressable>
            {selectableRoles.map(role => {
              const selected = selectedRoleId === role.roleId;
              return (
                <Pressable
                  key={role.roleId}
                  testID={`default-role-option-${role.roleId}`}
                  accessibilityRole="button"
                  accessibilityState={{selected}}
                  style={[
                    styles.roleChip,
                    selected ? styles.roleChipSelected : null,
                  ]}
                  onPress={() => setDefaultRoleId(role.roleId)}>
                  <View
                    style={[styles.roleChipDot, {backgroundColor: role.color}]}
                  />
                  <Text
                    variant="label"
                    style={selected ? styles.roleChipTextSelected : undefined}>
                    {role.name}
                  </Text>
                </Pressable>
              );
            })}
          </View>
          {selectableRoles.length === 0 ? (
            <Text variant="muted" style={styles.defaultRoleHint}>
              Todavía no hay otros roles. Crealos en Administrar roles para
              poder elegir uno.
            </Text>
          ) : null}
        </View>

        {submitError && (
          <Text variant="error" style={styles.submitError}>
            {submitError}
          </Text>
        )}
      </CustomScroll>

      <View style={styles.formActions}>
        <FormActions
          onSubmit={onSubmitWithPhoto}
          onCancel={handleCancel}
          submitTitle={isSaving ? 'Guardando…' : 'Guardar cambios'}
          cancelTitle="Cancelar"
          submitTestID="settings-save-button"
          isSubmitting={isSaving || isSubmitting}
          cancelable
        />
      </View>
      {cropEditor ? (
        <AvatarCropEditor
          key={cropEditor.uri}
          uri={cropEditor.uri}
          initialCrop={cropEditor.crop}
          onCancel={() => setCropEditor(null)}
          onConfirm={handleConfirmCrop}
        />
      ) : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    // Formulario angosto para que se lea bien, alineado al borde de la sección como el resto.
    maxWidth: 640,
    alignSelf: 'flex-start',
    width: '100%',
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    padding: spacing.lg,
    paddingBottom: spacing.md,
  },
  formActions: {
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.lg,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  photoSection: {
    marginBottom: spacing.xl,
  },
  formGroup: {
    gap: spacing.md,
  },
  submitError: {
    marginBottom: spacing.md,
    textAlign: 'center',
  },
  defaultRoleGroup: {
    marginBottom: spacing.lg,
    gap: spacing.xs,
  },
  defaultRoleLabel: {
    color: colors.textMuted,
  },
  defaultRoleHint: {
    marginBottom: spacing.xs,
  },
  roleChips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  roleChip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: 999,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  roleChipSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.iconButtonPress,
  },
  roleChipDot: {
    width: 10,
    height: 10,
    borderRadius: 5,
  },
  roleChipTextSelected: {
    color: colors.accent,
  },
});
