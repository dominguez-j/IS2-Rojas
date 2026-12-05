import type {ServerMember} from '../../server/model/ServerModel';
import type {UserProfileViewModel} from '@discordia/design-system';
import {PublicProfileModal} from './PublicProfileModal';
import {UserProfileModal} from '../../profile/view/UserProfileModal';

type HomeModalsProps = {
  profileViewModel: UserProfileViewModel;
  profileVisible: boolean;
  onProfileClose: () => void;
  onLogout: () => void;
  onConfigurePin?: () => void;
  onOpenTwoFactorSettings?: () => void;
  onOpenPoints?: () => void;
  onOpenBlockedUsers?: () => void;
  onOpenAccountSwitcher?: () => void;
  selectedMember: ServerMember | null;
  memberAvatarPreviewVisible: boolean;
  onMemberAvatarPreviewClose: () => void;
  onClosePublicProfile: () => void;
  onOpenMemberAvatarPreview: () => void;
  onCallPress?: () => void;
  onVideoCallPress?: () => void;
  onMessagePress?: () => void;
  onReportMemberPress?: () => void;
};

export function HomeModals({
  profileViewModel,
  profileVisible,
  onProfileClose,
  onLogout,
  onConfigurePin,
  onOpenTwoFactorSettings,
  onOpenPoints,
  onOpenBlockedUsers,
  onOpenAccountSwitcher,
  selectedMember,
  memberAvatarPreviewVisible,
  onMemberAvatarPreviewClose,
  onClosePublicProfile,
  onOpenMemberAvatarPreview,
  onCallPress,
  onVideoCallPress,
  onMessagePress,
  onReportMemberPress,
}: HomeModalsProps) {
  return (
    <>
      <UserProfileModal
        viewModel={profileViewModel}
        visible={profileVisible}
        onClose={onProfileClose}
        onLogout={onLogout}
        onConfigurePin={
          onConfigurePin
            ? () => {
                // Se cierra el perfil para que la pantalla del PIN no quede tapada por el modal.
                onProfileClose();
                onConfigurePin();
              }
            : undefined
        }
        onOpenTwoFactorSettings={
          onOpenTwoFactorSettings
            ? () => {
                onProfileClose();
                onOpenTwoFactorSettings();
              }
            : undefined
        }
        onOpenPoints={
          onOpenPoints
            ? () => {
                onProfileClose();
                onOpenPoints();
              }
            : undefined
        }
        onOpenAccountSwitcher={
          onOpenAccountSwitcher
            ? () => {
                onProfileClose();
                onOpenAccountSwitcher();
              }
            : undefined
        }
        onOpenBlockedUsers={
          onOpenBlockedUsers
            ? () => {
                onProfileClose();
                onOpenBlockedUsers();
              }
            : undefined
        }
      />
      <PublicProfileModal
        member={selectedMember}
        visible={Boolean(selectedMember)}
        onClose={onClosePublicProfile}
        onAvatarPress={onOpenMemberAvatarPreview}
        onCallPress={onCallPress}
        onVideoCallPress={onVideoCallPress}
        onMessagePress={onMessagePress}
        onReportPress={onReportMemberPress}
        avatarPreviewVisible={memberAvatarPreviewVisible}
        onAvatarPreviewClose={onMemberAvatarPreviewClose}
      />
    </>
  );
}
