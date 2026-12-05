import {Pressable} from 'react-native';

import {Avatar} from '@discordia/design-system';

import type {PublicUserSummary} from '../../features/server/model/ServerModel';
import {FadeModal} from './FadeModal';

export function DmAvatarPreview({
  user,
  visible,
  onClose,
  blurred = true,
}: {
  user: PublicUserSummary;
  visible: boolean;
  onClose: () => void;
  blurred?: boolean;
}) {
  return (
    <FadeModal
      visible={visible}
      onClose={onClose}
      testID="dm-avatar-preview"
      backdropTestID="dm-avatar-preview-backdrop"
      blurred={blurred}
      dimOpacity={0.7}>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Cerrar foto de ${user.name}`}
        onPress={onClose}
        testID="dm-avatar-preview-content">
        <Avatar
          label={user.initials}
          color={user.color}
          uri={user.photo}
          crop={user.avatarCrop}
          size={240}
          testID="dm-avatar-preview-image"
        />
      </Pressable>
    </FadeModal>
  );
}
