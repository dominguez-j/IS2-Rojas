import {useEffect, useRef, useState} from 'react';
import {Image, Modal, Platform, Pressable, View} from 'react-native';
import type {AvatarCrop} from '@discordia/contracts';
import Animated, {FadeIn} from 'react-native-reanimated';

import {
  CustomScroll,
  FeedbackToast,
  Icon,
  ModalBackdrop,
  Text,
  colors,
  spacing,
  type UserProfileViewModel,
} from '@discordia/design-system';

import {PushInstallationPause} from '../../push/view/PushInstallationPause';
import {useIsCompactLayout} from '../../../shared/layout/useIsCompactLayout';
import {useOwnThumbnail} from '../../../shared/profile/ProfileProvider';
import {useProfileModalController} from '../viewmodel/useProfileModalController';
import {CompactProfileContent} from './components/CompactProfileContent';
import {ProfileActions} from './components/ProfileActions';
import {ProfileAvatarPreview} from './components/ProfileAvatarPreview';
import {AvatarCropEditor} from './components/AvatarCropEditor';
import {ProfileDetailsForm} from './components/ProfileDetailsForm';
import {styles} from './UserProfileModal.styles';

type UserProfileModalProps = {
  viewModel: UserProfileViewModel;
  visible: boolean;
  onClose: () => void;
  onLogout?: () => void;
  onConfigurePin?: () => void;
  onOpenTwoFactorSettings?: () => void;
  onOpenPoints?: () => void;
  onOpenBlockedUsers?: () => void;
  onOpenAccountSwitcher?: () => void;
  blurred?: boolean;
};

export function UserProfileModal(props: UserProfileModalProps) {
  // Cada apertura tiene un borrador nuevo; la llegada del GET no remonta el modal.
  return <UserProfileModalContent key={String(props.visible)} {...props} />;
}

/** Orquesta los estados compacto, editable y de vista ampliada del perfil propio. */
function UserProfileModalContent({
  viewModel,
  visible,
  onClose,
  onLogout,
  onConfigurePin,
  onOpenTwoFactorSettings,
  onOpenPoints,
  onOpenBlockedUsers,
  onOpenAccountSwitcher,
  blurred = true,
}: UserProfileModalProps) {
  const isCompact = useIsCompactLayout() && Platform.OS !== 'web';
  const controller = useProfileModalController(viewModel, visible, onClose);
  const [avatarPreviewOpen, setAvatarPreviewOpen] = useState(false);
  const [cropEditor, setCropEditor] = useState<{
    uri: string;
    crop: AvatarCrop;
    discardSelectionOnCancel: boolean;
  } | null>(null);
  const cropRequest = useRef(0);
  useEffect(
    () => () => {
      cropRequest.current += 1;
    },
    [],
  );

  const pickAndCrop = async () => {
    const request = ++cropRequest.current;
    const result = await controller.handlePickImage();
    if (request !== cropRequest.current || !result?.ok) return;
    const image = result.image;
    if (!image.uri || !image.width || !image.height) return;
    setCropEditor({
      uri: image.uri,
      crop: {
        width: image.width,
        height: image.height,
        centerX: 5000,
        centerY: 5000,
        radius: 10000,
      },
      discardSelectionOnCancel: true,
    });
  };

  const thumbnail = useOwnThumbnail();
  const openCurrentCrop = async () => {
    const selected = viewModel.selectedAvatar;
    if (selected?.uri && selected.width && selected.height) {
      setAvatarPreviewOpen(false);
      setCropEditor({
        uri: selected.uri,
        crop: selected.crop ?? {
          width: selected.width,
          height: selected.height,
          centerX: 5000,
          centerY: 5000,
          radius: 10000,
        },
        discardSelectionOnCancel: false,
      });
      return;
    }
    if (viewModel.avatarPresentation?.pending) return;
    const profile = viewModel.userProfile;
    const request = ++cropRequest.current;
    let uri = viewModel.avatarUri;
    let crop =
      viewModel.editedAvatarCrop ??
      (thumbnail ? thumbnail.avatarCrop : profile?.avatarCrop);
    const uploadId = thumbnail
      ? thumbnail.avatarUploadId
      : profile?.avatarUploadId;
    if (!uploadId) return;
    if (uploadId !== profile?.avatarUploadId) {
      const original = await viewModel
        .loadOriginalAvatar(uploadId, () => request === cropRequest.current)
        .catch(() => null);
      if (request !== cropRequest.current) return;
      if (!original) {
        controller.showError('No se pudo cargar el avatar original.');
        return;
      }
      uri = original.uri;
      crop = original.crop;
    }
    if (!uri) return;
    const originalUri = uri;
    const open = (width: number, height: number) => {
      if (request !== cropRequest.current) return;
      if (width < 1 || height < 1 || width > 100000 || height > 100000) {
        controller.showError('No fue posible obtener el tamaño de la imagen');
        return;
      }
      setAvatarPreviewOpen(false);
      setCropEditor({
        uri: originalUri,
        crop: crop ?? {
          width,
          height,
          centerX: 5000,
          centerY: 5000,
          radius: 10000,
        },
        discardSelectionOnCancel: false,
      });
    };
    if (crop) open(crop.width, crop.height);
    else
      Image.getSize(originalUri, open, () => {
        if (request === cropRequest.current)
          controller.showError('No fue posible obtener el tamaño de la imagen');
      });
  };

  const handleClose = () => {
    cropRequest.current += 1;
    setAvatarPreviewOpen(false);
    setCropEditor(null);
    controller.handleClose();
  };

  useEffect(() => {
    if (!visible || Platform.OS !== 'web') return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      if (controller.colorDialogOpen) controller.cancelColorDialog();
      // Los modales hijos procesan Escape mediante su propio onCancel/onClose.
      else if (cropEditor || avatarPreviewOpen) return;
      else handleClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  });

  const profile = viewModel.userProfile;
  const compactProfile = viewModel.compactProfile;
  const hasAvatarDraft = Boolean(
    viewModel.selectedAvatar ||
    viewModel.editedAvatarCrop ||
    viewModel.avatarRemovalPending,
  );
  const confirmedThumbnail = hasAvatarDraft ? null : thumbnail;
  const displayedUri = confirmedThumbnail
    ? confirmedThumbnail.thumbnailUri
    : viewModel.avatarUri;
  const displayedCrop = viewModel.selectedAvatar
    ? (viewModel.selectedAvatar.crop ?? null)
    : confirmedThumbnail
      ? confirmedThumbnail.avatarCrop
      : (viewModel.editedAvatarCrop ?? profile?.avatarCrop);
  const canEditOriginal =
    !viewModel.avatarPresentation?.pending &&
    (thumbnail
      ? Boolean(thumbnail.avatarUploadId)
      : Boolean(profile?.avatarUploadId && viewModel.avatarUri));
  const actionProps = {
    hasChanges: controller.hasChanges,
    onSave: () => void controller.handleSave(),
    onLogout,
    onConfigurePin: profile ? onConfigurePin : undefined,
    onOpenTwoFactorSettings: profile ? onOpenTwoFactorSettings : undefined,
    onOpenPoints: profile ? onOpenPoints : undefined,
    onOpenBlockedUsers: profile ? onOpenBlockedUsers : undefined,
    onOpenAccountSwitcher,
  };
  const hasAccountActions = Boolean(
    actionProps.onLogout ||
    actionProps.onOpenAccountSwitcher ||
    actionProps.onConfigurePin ||
    actionProps.onOpenTwoFactorSettings ||
    actionProps.onOpenPoints ||
    actionProps.onOpenBlockedUsers,
  );

  return (
    <>
      <Modal
        visible={visible}
        transparent
        animationType="none"
        onRequestClose={handleClose}>
        <View style={styles.overlay}>
          <ModalBackdrop
            testID="user-profile-backdrop"
            blurred={blurred}
            accessibilityLabel="Cerrar perfil (fondo)"
            onPress={handleClose}
          />
          <Animated.View
            entering={FadeIn.duration(200)}
            style={[
              styles.modal,
              isCompact && styles.modalCompact,
              cropEditor ? styles.modalHidden : null,
            ]}
            pointerEvents={cropEditor ? 'none' : 'auto'}
            accessibilityElementsHidden={Boolean(cropEditor)}
            importantForAccessibility={
              cropEditor ? 'no-hide-descendants' : 'auto'
            }
            testID="user-profile-modal">
            <View
              style={[
                styles.modalHeader,
                isCompact && styles.modalHeaderCompact,
              ]}
              testID="profile-modal-header">
              {isCompact ? (
                <Text variant="title" style={styles.modalTitleCompact}>
                  Mi perfil
                </Text>
              ) : null}
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Cerrar perfil"
                style={[
                  styles.closeButton,
                  isCompact && styles.closeButtonCompact,
                ]}
                onPress={handleClose}>
                {isCompact ? (
                  <Icon
                    name="close"
                    width={20}
                    height={20}
                    color={colors.textPrimary}
                  />
                ) : (
                  <Text variant="title" style={styles.closeButtonText}>
                    ✕
                  </Text>
                )}
              </Pressable>
            </View>
            <CustomScroll
              testID="user-profile-scroll"
              style={styles.modalScroll}
              contentContainerStyle={[
                styles.modalContent,
                isCompact && styles.modalContentCompact,
              ]}
              indicatorWidth={Platform.OS === 'web' ? undefined : spacing.xs}
              keyboardShouldPersistTaps="handled">
              {profile ? (
                <ProfileDetailsForm
                  profile={profile}
                  avatarUri={displayedUri}
                  crop={displayedCrop}
                  onOpenAvatar={() => setAvatarPreviewOpen(true)}
                  onSaveStatusText={viewModel.saveStatusText}
                  controller={controller}
                  compact={isCompact}
                />
              ) : (
                <CompactProfileContent
                  profile={compactProfile}
                  loading={viewModel.loading}
                  onRetry={() => void viewModel.loadProfile()}
                />
              )}
              {visible ? <PushInstallationPause /> : null}
              {isCompact && hasAccountActions ? (
                <View style={styles.compactAccountActions}>
                  <Text variant="label">Preferencias y cuenta</Text>
                  <ProfileActions {...actionProps} compact showSave={false} />
                </View>
              ) : null}
            </CustomScroll>
            {isCompact ? (
              profile ? (
                <View style={styles.actionsFooter}>
                  <ProfileActions
                    compact
                    hasChanges={actionProps.hasChanges}
                    onSave={actionProps.onSave}
                  />
                </View>
              ) : null
            ) : (
              <View style={styles.actionsFooter}>
                {profile || onLogout || onOpenAccountSwitcher ? (
                  <ProfileActions
                    {...actionProps}
                    showSave={Boolean(profile)}
                  />
                ) : null}
              </View>
            )}
          </Animated.View>
          <FeedbackToast
            visible={Boolean(controller.saveFeedback)}
            message={controller.saveFeedback?.message ?? ''}
            tone={controller.saveFeedback?.tone}
            instantDismiss
            testID={
              controller.saveFeedback?.tone === 'error'
                ? 'profile-modal-error-toast'
                : 'profile-modal-success-toast'
            }
            onDismiss={controller.dismissSaveFeedback}
          />
        </View>
      </Modal>
      <ProfileAvatarPreview
        visible={visible && avatarPreviewOpen && Boolean(profile)}
        alias={profile?.alias ?? compactProfile?.alias ?? ''}
        avatarUri={displayedUri}
        fallbackColor={profile?.fallbackColor ?? compactProfile?.fallbackColor}
        onClose={() => setAvatarPreviewOpen(false)}
        onReplace={() => void pickAndCrop()}
        onEditCrop={
          viewModel.selectedAvatar || canEditOriginal
            ? () => void openCurrentCrop()
            : undefined
        }
        onDelete={() => {
          cropRequest.current += 1;
          void viewModel.removeAvatar();
        }}
      />
      {cropEditor ? (
        <AvatarCropEditor
          key={cropEditor.uri}
          uri={cropEditor.uri}
          initialCrop={cropEditor.crop}
          onCancel={() => {
            if (cropEditor.discardSelectionOnCancel) viewModel.revertAvatar();
            setCropEditor(null);
          }}
          onConfirm={crop => {
            viewModel.setAvatarCrop(crop);
            setCropEditor(null);
          }}
        />
      ) : null}
    </>
  );
}
