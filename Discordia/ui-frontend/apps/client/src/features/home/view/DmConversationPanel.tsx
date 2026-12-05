import type {DownloadAttachment} from '../../../shared/attachments/MessageAttachmentLink';
import {usePresenceStatuses} from '../../../shared/realtime/RealtimeProvider';
import type {AttachmentTransferControls} from '../../../shared/attachments/useAttachmentTransfers';
import {useOpenPushMute} from '../../push/view/PushMuteProvider';
import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import {useState} from 'react';
import {Pressable, StyleSheet, TouchableOpacity, View} from 'react-native';

import {
  Icon,
  StateAvatar,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import type {
  ChatMessage,
  DirectMessageConversation,
} from '../../server/model/ServerModel';
import {BackButton} from '../../../shared/components/BackButton';
import {DmAvatarPreview} from '../../../shared/components/DmAvatarPreview';
import {DmProfileSidebar} from './DmProfileSidebar';
import {PublicProfileModal} from './PublicProfileModal';
import {usePublicProfileSummary} from '../../../shared/profile/ProfileProvider';
import {useBlocks} from '../../../shared/blocks/BlocksProvider';
import {getStateColor, presentedState} from '../../../shared/utils/memberState';
import {MessageInput} from '../../server/view/MessageInput';
import {MessageList} from '../../server/view/MessageList';
import {PrivateCallPanel} from '../../voice/view/PrivateCallPanel';
import {
  draftCallMessage,
  usePrivateCalls,
} from '../../voice/viewmodel/usePrivateCalls';

export function DmConversationPanel({
  conversation,
  onBack,
  draft,
  onChangeDraft,
  messages = [],
  onSubmit,
  attachmentTransfer,
  onDownloadAttachment,
  currentUserName = 'Usuario',
  currentUserInitials = 'US',
  currentUserPhoto = null,
  currentUserCrop,
  compact = false,
  onViewFullProfile,
  onSearch,
  highlightedMessageId = null,
  jumpingToMessage = false,
  hasOlderMessages = false,
  loadingOlderMessages = false,
  onLoadOlderMessages,
  onEditMessage,
  onDeleteMessage,
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
}: {
  conversation: DirectMessageConversation;
  onBack?: () => void;
  draft: string;
  onChangeDraft: (conversationId: string, text: string) => void;
  messages?: ChatMessage[];
  onSubmit?: () => void;
  attachmentTransfer?: AttachmentTransferControls;
  onDownloadAttachment?: DownloadAttachment;
  currentUserName?: string;
  currentUserInitials?: string;
  currentUserPhoto?: string | null;
  currentUserCrop?: ChatMessage['authorCrop'];
  compact?: boolean;
  onViewFullProfile?: () => void;
  /** Abre la búsqueda dentro de esta conversación. */
  onSearch?: () => void;
  highlightedMessageId?: string | null;
  /** Se está cargando el mensaje elegido en la búsqueda. */
  jumpingToMessage?: boolean;
  hasOlderMessages?: boolean;
  loadingOlderMessages?: boolean;
  onLoadOlderMessages?: () => void;
  onEditMessage?: (messageId: string, text: string) => Promise<boolean> | void;
  onDeleteMessage?: (messageId: string) => void;
  /** Mismo estado de audio que la barra de voz: se comparte con los controles de la llamada. */
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
}) {
  const openPushMute = useOpenPushMute();
  const peerUsername = conversation.username?.toLowerCase();
  const [profileVisible, setProfileVisible] = useState(() => !compact);
  const [avatarPreviewVisible, setAvatarPreviewVisible] = useState(false);
  const [fullProfileVisible, setFullProfileVisible] = useState(false);
  const summary = usePublicProfileSummary(conversation.username);
  // Alias, presencia y miniatura salen del resumen público; la conversación
  // sigue identificándose por `conversation.id` para borradores y mensajes.
  const presence = usePresenceStatuses([conversation.username]).get(
    peerUsername ?? '',
  );
  const withSummary = applyPublicProfileSummary(conversation, summary);
  const user = {
    ...withSummary,
    state: presentedState(withSummary.state, presence),
  };
  const blocks = useBlocks();
  const peerBlocked = blocks.isBlocked(conversation.username);
  const privateCalls = usePrivateCalls();
  // `start` ignora la llamada si ya hay una en curso o una entrante sonando.
  const callBusy =
    !privateCalls.available || privateCalls.phase !== 'idle' || peerBlocked;
  const callHere = privateCalls.current?.conversationId === conversation.id;
  const noticeHere = privateCalls.notice?.conversationId === conversation.id;
  // Un borrador todavía no existe en el servidor, así que no puede llamarse: el toque deja el aviso.
  const pressCall = (video: boolean) => {
    if (conversation.id.startsWith('draft:')) {
      privateCalls.notify(conversation.id, draftCallMessage(user.name));
      return;
    }
    void privateCalls.start(
      {
        conversationId: conversation.id,
        username: conversation.username ?? conversation.name,
        // Con el alias aplicado: es el nombre de la barra "Volver a la llamada con …".
        name: user.name,
      },
      {video},
    );
  };
  // En un DM todos los mensajes ajenos son del otro participante. Se completan
  // con su perfil resumido para que el avatar, alias y color coincidan con el
  // encabezado y el listado.
  const displayedMessages = messages.map(message =>
    message.isCurrentUser
      ? message
      : {
          ...message,
          authorName: user.name,
          authorInitials: user.initials,
          authorColor: user.color,
          authorPhoto: user.photo,
          authorCrop: user.avatarCrop,
        },
  );

  if (compact && profileVisible) {
    return (
      <>
        <DmProfileSidebar
          user={user}
          compact
          onBack={() => setProfileVisible(false)}
          onAvatarPress={() => setAvatarPreviewVisible(true)}
          onViewFullProfile={
            compact ? () => setFullProfileVisible(true) : onViewFullProfile
          }
        />
        <DmAvatarPreview
          user={user}
          visible={avatarPreviewVisible}
          onClose={() => setAvatarPreviewVisible(false)}
        />
        <PublicProfileModal
          member={user}
          visible={fullProfileVisible}
          onClose={() => setFullProfileVisible(false)}
          onAvatarPress={() => setAvatarPreviewVisible(true)}
        />
      </>
    );
  }

  return (
    <View style={styles.row}>
      <View style={styles.container}>
        <View style={styles.header}>
          {onBack ? (
            <BackButton
              onPress={onBack}
              accessibilityLabel="Volver a los mensajes directos"
            />
          ) : null}
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Ampliar avatar de ${user.name}`}
            onPress={() => setAvatarPreviewVisible(true)}>
            <StateAvatar
              label={user.initials}
              color={user.color}
              uri={user.photo}
              crop={user.avatarCrop}
              size={32}
              testID="dm-header-avatar"
              stateColor={getStateColor(user.state)}
            />
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Abrir el perfil de ${user.name}`}
            testID="dm-header-name"
            style={styles.nameButton}
            onPress={() => setFullProfileVisible(true)}>
            <Text variant="body" style={styles.name} numberOfLines={1}>
              {user.name}
            </Text>
          </Pressable>
          {openPushMute && peerUsername ? (
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel={`Notificaciones de la conversación con ${user.name}`}
              style={styles.callButton}
              onPress={() =>
                openPushMute({
                  scope: 'user',
                  id: peerUsername,
                  label: user.name,
                })
              }>
              <Icon
                name="volumeOff"
                color={colors.textMuted}
                width={20}
                height={20}
              />
            </TouchableOpacity>
          ) : null}
          {onSearch ? (
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel="Buscar en la conversación"
              testID="dm-search-button"
              style={styles.callButton}
              onPress={onSearch}>
              <Icon
                name="search"
                color={colors.textMuted}
                width={20}
                height={20}
              />
            </TouchableOpacity>
          ) : null}
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel={`Llamar a ${user.name}`}
            accessibilityState={{disabled: callBusy}}
            disabled={callBusy}
            style={[
              styles.callButton,
              callBusy ? styles.disabledControl : null,
            ]}
            onPress={() => pressCall(false)}>
            <Icon name="call" color={colors.textMuted} width={20} height={20} />
          </TouchableOpacity>
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel={`Iniciar videollamada con ${user.name}`}
            accessibilityState={{disabled: callBusy}}
            disabled={callBusy}
            testID="dm-video-call-button"
            style={[
              styles.callButton,
              callBusy ? styles.disabledControl : null,
            ]}
            onPress={() => pressCall(true)}>
            <Icon
              name="camera"
              color={colors.textMuted}
              width={20}
              height={20}
            />
          </TouchableOpacity>
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel={
              profileVisible ? 'Ocultar perfil' : 'Mostrar perfil'
            }
            accessibilityState={{selected: profileVisible}}
            style={styles.profileButton}
            onPress={() => setProfileVisible(visible => !visible)}>
            <Icon
              name="person"
              color={profileVisible ? colors.textPrimary : colors.textMuted}
              width={20}
              height={20}
            />
          </TouchableOpacity>
        </View>

        {callHere || noticeHere ? (
          <PrivateCallPanel
            conversationId={conversation.id}
            peer={{
              name: user.name,
              initials: user.initials,
              color: user.color,
              photo: user.photo,
              crop: user.avatarCrop,
            }}
            local={{
              name: currentUserName,
              initials: currentUserInitials,
              photo: currentUserPhoto,
              crop: currentUserCrop,
            }}
            muted={muted}
            deafened={deafened}
            onToggleMute={onToggleMute}
            onToggleDeafen={onToggleDeafen}
          />
        ) : null}

        <MessageList
          onDownloadAttachment={onDownloadAttachment}
          channel={null}
          messages={displayedMessages}
          currentUserName={currentUserName}
          currentUserInitials={currentUserInitials}
          currentUserPhoto={currentUserPhoto}
          currentUserCrop={currentUserCrop}
          highlightedMessageId={highlightedMessageId}
          jumpingToMessage={jumpingToMessage}
          hasOlder={hasOlderMessages}
          loadingOlder={loadingOlderMessages}
          onLoadOlder={onLoadOlderMessages}
          onAuthorPress={() => setFullProfileVisible(true)}
          onMessageActions={
            onEditMessage && onDeleteMessage
              ? {
                  onEdit: (message: ChatMessage, text: string) =>
                    onEditMessage(message.id, text),
                  onDelete: (message: ChatMessage) =>
                    onDeleteMessage(message.id),
                }
              : undefined
          }
          emptyContent={
            <View style={styles.emptyState}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={`Ampliar foto de ${user.name}`}
                onPress={() => setAvatarPreviewVisible(true)}>
                <StateAvatar
                  label={user.initials}
                  color={user.color}
                  uri={user.photo}
                  crop={user.avatarCrop}
                  size={72}
                  testID="dm-empty-avatar"
                  stateColor={getStateColor(user.state)}
                />
              </Pressable>
              <Text variant="title" style={styles.emptyTitle}>
                {user.name}
              </Text>
              <Text variant="muted" style={styles.notice}>
                Este es el comienzo de tu conversación. Los mensajes se guardan
                en el servidor y el destinatario los recibe en tiempo real.
              </Text>
            </View>
          }
        />

        {peerBlocked ? (
          <View style={styles.blockedNotice} testID="dm-blocked-notice">
            <Text variant="muted">
              Bloqueaste a {user.name}. Para volver a escribirle o llamarlo,
              desbloquealo desde su perfil.
            </Text>
          </View>
        ) : null}
        <MessageInput
          key={conversation.id}
          placeholder={`Escribir a ${user.name}`}
          value={draft}
          onChangeText={text => onChangeDraft(conversation.id, text)}
          onSubmit={onSubmit}
          attachmentTransfer={attachmentTransfer}
          blocked={peerBlocked}
          blockedPlaceholder={`Desbloqueá a ${user.name} para enviar mensajes`}
        />
      </View>
      {!compact && profileVisible ? (
        <DmProfileSidebar
          user={user}
          onAvatarPress={() => setAvatarPreviewVisible(true)}
          onViewFullProfile={() => setFullProfileVisible(true)}
        />
      ) : null}
      <DmAvatarPreview
        user={user}
        visible={avatarPreviewVisible && !fullProfileVisible}
        onClose={() => setAvatarPreviewVisible(false)}
      />
      <PublicProfileModal
        member={user}
        visible={fullProfileVisible}
        onClose={() => setFullProfileVisible(false)}
        onAvatarPress={() => setAvatarPreviewVisible(true)}
        avatarPreviewVisible={avatarPreviewVisible}
        onAvatarPreviewClose={() => setAvatarPreviewVisible(false)}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  row: {
    flex: 1,
    flexDirection: 'row',
    minWidth: 0,
  },
  container: {
    flex: 1,
    minWidth: 0,
  },
  header: {
    height: 56,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  // El nombre ocupa el espacio restante del encabezado para que los botones de
  // llamada y perfil queden pegados a la derecha; el texto se trunca por dentro.
  nameButton: {
    flex: 1,
    minWidth: 0,
  },
  name: {
    fontWeight: '700',
    flexShrink: 1,
  },
  profileButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  callButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  disabledControl: {
    opacity: 0.4,
  },

  emptyState: {
    flexGrow: 1,
    alignItems: 'flex-start',
    justifyContent: 'flex-end',
    padding: spacing.lg,
    gap: spacing.sm,
  },
  emptyTitle: {
    marginTop: spacing.xs,
  },
  notice: {
    marginTop: spacing.xs,
    maxWidth: 440,
  },
  blockedNotice: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.divider,
    backgroundColor: colors.input,
  },
});
