import {View} from 'react-native';

import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  type UserProfile,
} from '@discordia/contracts';
import {
  USER_ALIAS_MAX_LENGTH,
  USER_ALIAS_MIN_LENGTH,
  USER_DESCRIPTION_MAX_LENGTH,
  CustomStatus,
  InlineEditField,
  Text,
} from '@discordia/design-system';
import {formatMemberSince} from '../../../../shared/format/memberSince';

import type {useProfileModalController} from '../../viewmodel/useProfileModalController';
import {styles} from '../UserProfileModal.styles';
import {AvatarPicker} from './AvatarPicker';
import {ProfileColorField} from './ProfileColorField';
import {StatusSelector} from './StatusSelector';

type ProfileDetailsFormProps = {
  profile: UserProfile;
  avatarUri: string | null;
  crop?: UserProfile['avatarCrop'];
  onOpenAvatar: () => void;
  onSaveStatusText: (text: string) => void;
  controller: ReturnType<typeof useProfileModalController>;
  compact?: boolean;
};

export function ProfileDetailsForm({
  profile,
  avatarUri,
  crop,
  onOpenAvatar,
  onSaveStatusText,
  controller,
  compact = false,
}: ProfileDetailsFormProps) {
  const {
    editingField,
    setEditingField,
    emojiPickerOpen,
    setEmojiPickerOpen,
    selectedStatus,
    setSelectedStatus,
    editColor,
    editValues,
    colorDialogOpen,
    draftColor,
    setDraftColor,
    openColorDialog,
    cancelColorDialog,
    confirmColorDialog,
    aliasInvalid,
    descriptionInvalid,
    statusColor,
    startEditing,
    handleChange,
  } = controller;

  return (
    <>
      <View
        style={compact ? styles.headerRowCompact : styles.headerRow}
        testID="profile-identity">
        <View
          style={compact ? undefined : styles.avatarStatusRow}
          testID="profile-avatar-status-row">
          <AvatarPicker
            alias={profile.alias}
            avatarUri={avatarUri}
            crop={crop}
            fallbackColor={
              profile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR
            }
            stateColor={statusColor}
            size={compact ? 64 : undefined}
            onPreview={onOpenAvatar}
          />
        </View>
        <View style={compact ? styles.headerTextCompact : styles.headerText}>
          <Text
            variant="title"
            style={compact ? styles.profileNameCompact : styles.profileName}
            numberOfLines={2}>
            {profile.username}
          </Text>
          <Text
            variant="subtitle"
            style={compact ? styles.profileEmailCompact : styles.profileEmail}
            numberOfLines={2}>
            {profile.email}
          </Text>
        </View>
        <View style={styles.headerStatus}>
          <CustomStatus
            value={profile.statusText}
            presentation="field"
            editable
            onSave={onSaveStatusText}
            onDelete={() => onSaveStatusText('')}
            testID="profile-custom-status"
          />
        </View>
      </View>
      <InlineEditField
        label="Alias"
        field="alias"
        maxLength={USER_ALIAS_MAX_LENGTH}
        placeholder="Tu nombre para mostrar"
        isEditing={editingField === 'alias'}
        value={editValues.alias}
        onPress={() => startEditing('alias', editValues.alias)}
        onChangeText={value => handleChange('alias', value)}
        onBlur={() => setEditingField(null)}
        onEmojiSelect={() => {}}
        emojiPickerOpen={emojiPickerOpen}
        onEmojiPickerOpenChange={setEmojiPickerOpen}
      />
      {aliasInvalid ? (
        <Text variant="error" testID="profile-alias-error">
          {`El alias debe tener entre ${USER_ALIAS_MIN_LENGTH} y ${USER_ALIAS_MAX_LENGTH} caracteres.`}
        </Text>
      ) : null}
      <ProfileColorField
        color={editColor}
        draftColor={draftColor}
        open={colorDialogOpen}
        onOpen={openColorDialog}
        onDraftChange={setDraftColor}
        onConfirm={confirmColorDialog}
        onCancel={cancelColorDialog}
      />
      <InlineEditField
        label="Descripción"
        field="description"
        multiline
        maxLength={USER_DESCRIPTION_MAX_LENGTH}
        placeholder="Contale algo a los demás sobre vos"
        isEditing={editingField === 'description'}
        value={editValues.description}
        onPress={() => startEditing('description', editValues.description)}
        onChangeText={value => handleChange('description', value)}
        onBlur={() => setEditingField(null)}
        onEmojiSelect={(emoji: string) =>
          handleChange('description', editValues.description + emoji)
        }
        emojiPickerOpen={emojiPickerOpen}
        onEmojiPickerOpenChange={setEmojiPickerOpen}
      />
      {descriptionInvalid ? (
        <Text variant="error">
          La descripción contiene un carácter no admitido.
        </Text>
      ) : null}
      <StatusSelector
        selectedStatus={selectedStatus}
        onSelectStatus={setSelectedStatus}
      />
      <Text variant="muted" style={styles.memberSince}>
        Miembro desde{' '}
        {formatMemberSince(profile.createdAt) ?? profile.createdAt}
      </Text>
    </>
  );
}
