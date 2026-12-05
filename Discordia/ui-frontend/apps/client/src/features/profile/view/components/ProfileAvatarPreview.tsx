import {useState} from 'react';
import {Image, Pressable, useWindowDimensions, View} from 'react-native';

import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {
  Avatar,
  Icon,
  SecondaryButton,
  colors,
  spacing,
} from '@discordia/design-system';
import {FadeModal} from '../../../../shared/components/FadeModal';

import {styles} from '../UserProfileModal.styles';

type ProfileAvatarPreviewProps = {
  visible: boolean;
  alias: string;
  avatarUri: string | null;
  fallbackColor?: string;
  onClose: () => void;
  onReplace: () => void;
  onEditCrop?: () => void;
  onDelete: () => void;
};

export function ProfileAvatarPreview({
  visible,
  alias,
  avatarUri,
  fallbackColor,
  onClose,
  onReplace,
  onEditCrop,
  onDelete,
}: ProfileAvatarPreviewProps) {
  const {width, height} = useWindowDimensions();
  const size = Math.max(
    96,
    Math.min(480, width - 2 * spacing.xl, height - 160),
  );
  const [failedUri, setFailedUri] = useState<string | null>(null);

  return (
    <FadeModal
      visible={visible}
      onClose={onClose}
      testID="profile-avatar-preview"
      backdropTestID="profile-avatar-preview-backdrop"
      dimOpacity={0.15}>
      <Pressable
        onPress={onClose}
        accessibilityLabel="Cerrar vista de imagen"
        style={styles.avatarPreviewContent}
        testID="profile-avatar-preview-content">
        <View style={styles.avatarPreviewBack}>
          <SecondaryButton
            compact
            title=""
            accessibilityLabel="Volver al perfil"
            onPress={onClose}
            icon={<Icon name="arrowBack" color={colors.textPrimary} />}
            textColor={colors.textPrimary}
          />
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Imagen de perfil ampliada"
          onPress={event => event.stopPropagation()}>
          {avatarUri && avatarUri !== failedUri ? (
            <Image
              source={{uri: avatarUri}}
              resizeMode="contain"
              onError={() => setFailedUri(avatarUri)}
              style={{width: size, height: size}}
              testID="profile-avatar-preview-image"
            />
          ) : (
            <Avatar
              label={alias.trim().slice(0, 1).toUpperCase() || '?'}
              color={fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR}
              size={size}
              testID="profile-avatar-preview-image"
            />
          )}
        </Pressable>
        <View style={styles.avatarPreviewActions}>
          {onEditCrop ? (
            <View style={styles.avatarPreviewButton}>
              <SecondaryButton
                compact
                title="Editar recorte"
                accessibilityLabel="Editar recorte de foto de perfil"
                onPress={onEditCrop}
                textColor={colors.textPrimary}
              />
            </View>
          ) : null}
          <View style={styles.avatarPreviewButton}>
            <SecondaryButton
              compact
              title="Reemplazar"
              accessibilityLabel="Reemplazar foto de perfil"
              onPress={() => {
                onClose();
                onReplace();
              }}
              textColor={colors.accent}
            />
          </View>
          <View style={styles.avatarPreviewButton}>
            <SecondaryButton
              compact
              title="Eliminar"
              accessibilityLabel="Eliminar foto de perfil"
              disabled={!avatarUri}
              onPress={() => {
                onClose();
                onDelete();
              }}
              textColor={colors.danger}
            />
          </View>
        </View>
      </Pressable>
    </FadeModal>
  );
}
