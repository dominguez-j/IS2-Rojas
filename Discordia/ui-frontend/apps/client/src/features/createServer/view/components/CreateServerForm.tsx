import {useState} from 'react';
import {StyleSheet, View} from 'react-native';
import {useWatch} from 'react-hook-form';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  CustomScroll,
  FormActions,
  FormControllerTextInput,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';
import type {PickedAvatarImage} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

import {useCreateServerForm} from '../../viewmodel/useCreateServerForm';
import {CreateServerRepository} from '../../model/CreateServerRepository';
import type {ServerIconImage} from '../../../serverIcons/model/ServerIconModel';
import {pickServerIconImage} from '../../../serverIcons/model/pickServerIconImage';
import {ServerAvatarPicker} from '../../../server/view/components/ServerAvatarPicker';
import {AvatarCropEditor} from '../../../profile/view/components/AvatarCropEditor';

type CreateServerFormInputType = {
  repository: CreateServerRepository;
  uploadIcon?: (
    serverId: string,
    image: ServerIconImage,
    previewUri: string,
  ) => Promise<void>;
  onCreated?: () => void;
  onCancel?: () => void;
  setSubmitError?: (error: string | null) => void;
};

type CropEditorState = {
  image: PickedAvatarImage;
  crop: AvatarCrop;
};

export function CreateServerForm({
  repository,
  uploadIcon,
  onCreated,
  onCancel,
  setSubmitError,
}: CreateServerFormInputType) {
  const {control, isSubmitting, handleSubmit, onSubmit, icon, setIcon} =
    useCreateServerForm({
      repository,
      uploadIcon,
      onCreated,
      setSubmitError,
    });
  const name = useWatch({control, name: 'name'});
  const [photoError, setPhotoError] = useState<string | null>(null);
  const [cropEditor, setCropEditor] = useState<CropEditorState | null>(null);

  const handlePickPhoto = async () => {
    setPhotoError(null);
    const pick = await pickServerIconImage();
    if (pick.status === 'picked') {
      setCropEditor({image: pick.image, crop: pick.crop});
    } else if (pick.status === 'error') {
      setPhotoError(pick.message);
    }
  };

  const handleEditCrop = () => {
    if (icon) setCropEditor({image: icon.image, crop: icon.crop});
  };

  const handleRemovePhoto = () => {
    setIcon(null);
    setPhotoError(null);
  };

  const handleConfirmCrop = (crop: AvatarCrop) => {
    if (cropEditor) setIcon({image: cropEditor.image, crop});
    setCropEditor(null);
  };

  return (
    <Animated.View entering={FadeInDown.duration(400)} style={styles.form}>
      <CustomScroll
        testID="create-server-scroll"
        contentSized
        indicatorWidth={spacing.sm}
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title">Crear un servidor</Text>
        <Text variant="subtitle" style={styles.subtitle}>
          Tu servidor es donde te juntás con tus amigos. Creá el tuyo y empezá a
          hablar.
        </Text>
        {uploadIcon ? (
          <View style={styles.photoSection} testID="create-server-icon-picker">
            <ServerAvatarPicker
              username={name.trim() || 'Servidor'}
              avatarUri={icon?.image.uri ?? null}
              crop={icon?.crop ?? null}
              stateColor={colors.success}
              hasCustomPhoto={icon !== null}
              avatarError={photoError}
              onPickImage={handlePickPhoto}
              onEditCrop={icon ? handleEditCrop : undefined}
              onRemoveAvatar={handleRemovePhoto}
              onAvatarError={setPhotoError}
            />
          </View>
        ) : null}
        <FormControllerTextInput
          control={control}
          name="name"
          placeholder=""
          testID="text-input-name-create-server-form"
          label="NOMBRE DE SERVIDOR"
          hint="Campo obligatorio. Entre 1 y 100 caracteres."
          editable={!isSubmitting}
          autocomplete="off"
        />
        <FormControllerTextInput
          control={control}
          name="description"
          placeholder=""
          testID="text-input-description-create-server-form"
          label="DESCRIPCION"
          hint="Campo opcional. No más de 1024 caracteres."
          editable={!isSubmitting}
          autocomplete="off"
        />

        <Text variant="hint" style={styles.legalText}>
          Al crear un servidor, aceptás las Directivas de la comunidad de
          Discordia.
        </Text>
      </CustomScroll>
      <View style={styles.footer}>
        <FormActions
          onCancel={onCancel}
          onSubmit={handleSubmit(onSubmit)}
          cancelTitle="Cancelar"
          submitTitle="Crear"
          submitTestID="create-server-submit-button"
          isSubmitting={isSubmitting}
        />
      </View>
      {cropEditor ? (
        <AvatarCropEditor
          key={cropEditor.image.uri}
          uri={cropEditor.image.uri}
          initialCrop={cropEditor.crop}
          onCancel={() => setCropEditor(null)}
          onConfirm={handleConfirmCrop}
        />
      ) : null}
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  form: {
    flexShrink: 1,
    minHeight: 0,
  },
  scroll: {
    flexShrink: 1,
    minHeight: 0,
  },
  scrollContent: {
    paddingEnd: spacing.md,
  },
  subtitle: {
    marginTop: spacing.md,
    marginBottom: spacing.md,
    lineHeight: 20,
  },
  legalText: {
    marginTop: spacing.md,
    lineHeight: 18,
  },
  footer: {
    flexShrink: 0,
    marginTop: spacing.md,
  },
  photoSection: {
    alignItems: 'center',
    marginBottom: spacing.md,
  },
});
