import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import {usePresenceStatuses} from '../../../shared/realtime/RealtimeProvider';
import {
  useProfile,
  usePublicProfileSummaries,
} from '../../../shared/profile/ProfileProvider';
import {useState} from 'react';
import {
  Pressable,
  StyleSheet,
  TextInput,
  TouchableOpacity,
  View,
} from 'react-native';
import type {TextStyle} from 'react-native';

import {
  CustomScroll,
  Icon,
  InputPlaceholder,
  StateAvatar,
  Text,
  UserFooter,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import type {DirectMessageConversation} from '../../server/model/ServerModel';
import {getStateColor, presentedState} from '../../../shared/utils/memberState';
import {VoiceConnectedBar} from '../../voice/view/VoiceConnectedBar';

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

export function DmSidebar({
  conversations,
  activeConversationId,
  onSelectConversation,
  onNewDirectMessage,
  onLogout,
  onOpenFriends,
  compact = false,
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
  onOpenVoiceChannel,
}: {
  conversations: DirectMessageConversation[];
  activeConversationId: string | null;
  onSelectConversation: (conversationId: string) => void;
  onNewDirectMessage?: () => void;
  onLogout: () => void;
  onOpenFriends?: () => void;
  compact?: boolean;
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
  onOpenVoiceChannel?: (serverId: string, channelId: string) => void;
}) {
  const {compactProfile, fullProfile} = useProfile();
  const publicProfiles = usePublicProfileSummaries(
    conversations.map(conversation => conversation.username),
  );
  const presence = usePresenceStatuses(
    conversations.map(conversation => conversation.username),
  );
  const [searchFocused, setSearchFocused] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [hoveredConversationId, setHoveredConversationId] = useState<
    string | null
  >(null);

  const displayedConversations = conversations.map(conversation =>
    applyPublicProfileSummary(
      conversation,
      conversation.username
        ? publicProfiles[conversation.username.toLowerCase()]
        : null,
    ),
  );
  const normalizedQuery = searchQuery.trim().toLowerCase();
  const filteredConversations = normalizedQuery
    ? displayedConversations.filter(
        conversation =>
          conversation.name.toLowerCase().includes(normalizedQuery) ||
          conversation.username?.toLowerCase().includes(normalizedQuery),
      )
    : displayedConversations;

  return (
    <View style={[styles.column, compact ? styles.columnCompact : null]}>
      <View
        testID="home-conversation-search-shell"
        style={[
          styles.searchBox,
          searchFocused ? styles.searchBoxFocused : null,
        ]}>
        <TextInput
          testID="home-conversation-search"
          accessibilityLabel="Buscar conversación"
          style={[styles.searchInput, noNativeFocusRing]}
          placeholder="Buscar conversación"
          placeholderTextColor="transparent"
          underlineColorAndroid="transparent"
          value={searchQuery}
          onChangeText={setSearchQuery}
          onFocus={() => setSearchFocused(true)}
          onBlur={() => setSearchFocused(false)}
        />
        {searchQuery ? null : (
          <InputPlaceholder
            text="Buscar conversación"
            style={styles.placeholder}
          />
        )}
      </View>

      <View style={styles.homeActions}>
        <TouchableOpacity
          accessibilityRole="button"
          style={styles.friendsRow}
          onPress={onOpenFriends}>
          <View style={styles.onlineDot} />
          <Text variant="body">Amigos</Text>
        </TouchableOpacity>
      </View>

      <CustomScroll
        testID="home-conversation-list"
        style={styles.conversationScroll}
        contentContainerStyle={styles.list}>
        <View style={styles.sectionHeader}>
          <Text variant="label" style={styles.sectionLabel}>
            MENSAJES DIRECTOS
          </Text>
          {onNewDirectMessage ? (
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel="Nuevo mensaje directo"
              testID="home-new-dm-button"
              style={styles.newDirectMessageButton}
              onPress={onNewDirectMessage}>
              <Icon
                name="add"
                color={colors.textMuted}
                width={18}
                height={18}
              />
            </TouchableOpacity>
          ) : null}
        </View>

        {filteredConversations.map(conversation => {
          const active = conversation.id === activeConversationId;
          const hovered = hoveredConversationId === conversation.id;
          const summary = conversation.username
            ? publicProfiles[conversation.username.toLowerCase()]
            : undefined;

          return (
            <Pressable
              key={conversation.id}
              accessibilityRole="button"
              accessibilityLabel={`Conversación con ${conversation.name}`}
              accessibilityState={{
                selected: active,
              }}
              style={({pressed}) => [
                styles.conversationRow,
                active ? styles.conversationActive : null,
                !active && hovered ? styles.conversationHover : null,
                pressed ? styles.rowPressed : null,
              ]}
              onPress={() => onSelectConversation(conversation.id)}
              onHoverIn={() => setHoveredConversationId(conversation.id)}
              onHoverOut={() => setHoveredConversationId(null)}>
              <StateAvatar
                label={conversation.initials}
                stateColor={getStateColor(
                  presentedState(
                    summary?.state ?? conversation.state,
                    conversation.username
                      ? presence.get(conversation.username.toLowerCase())
                      : undefined,
                  ),
                )}
                color={summary?.fallbackColor ?? conversation.color}
                uri={summary?.thumbnailUri ?? null}
                crop={summary?.avatarCrop}
                size={32}
                testID={`dm-conversation-avatar-${conversation.id}`}
                indicatorTestID={`dm-conversation-state-${conversation.id}`}
              />
              <View style={styles.conversationText}>
                <Text
                  variant="body"
                  numberOfLines={1}
                  style={
                    !active && hovered ? styles.conversationNameHover : null
                  }>
                  {summary?.alias || conversation.name}
                </Text>
                <Text
                  variant="muted"
                  numberOfLines={1}
                  style={
                    !active && hovered ? styles.conversationPreviewHover : null
                  }>
                  {conversation.lastMessagePreview}
                </Text>
              </View>
              {conversation.unreadCount &&
              conversation.id !== activeConversationId ? (
                <View style={styles.badge}>
                  <Text variant="button" style={styles.badgeText}>
                    {conversation.unreadCount}
                  </Text>
                </View>
              ) : null}
            </Pressable>
          );
        })}
      </CustomScroll>

      <VoiceConnectedBar
        onOpenChannel={onOpenVoiceChannel}
        onOpenConversation={onSelectConversation}
      />
      <UserFooter
        profile={compactProfile.data ?? fullProfile.data}
        avatarUri={
          compactProfile.data
            ? compactProfile.data.photo
            : (fullProfile.data?.photo ?? null)
        }
        onPress={onLogout}
        muted={muted}
        deafened={deafened}
        onToggleMute={onToggleMute}
        onToggleDeafen={onToggleDeafen}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  column: {
    width: 240,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.card,
  },
  columnCompact: {
    width: undefined,
    flexGrow: 1,
    flexShrink: 1,
  },
  searchBox: {
    margin: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: 6,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  searchBoxFocused: {
    borderColor: colors.accent,
  },
  searchInput: {
    minWidth: 0,
    borderWidth: 0,
    borderColor: 'transparent',
    outlineWidth: 0,
    outlineColor: 'transparent',
    padding: 0,
    backgroundColor: 'transparent',
    color: colors.textPrimary,
    fontSize: 13,
  },
  placeholder: {
    left: spacing.sm,
    right: spacing.sm,
    top: 6,
    fontSize: 13,
  },
  homeActions: {
    flexDirection: 'row',
    alignItems: 'center',
    marginHorizontal: spacing.sm,
    marginBottom: spacing.sm,
    gap: spacing.xs,
  },
  conversationScroll: {
    flex: 1,
    minHeight: 0,
  },
  friendsRow: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.input,
  },
  onlineDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: colors.success,
  },
  list: {
    paddingBottom: spacing.md,
  },
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.md,
    marginBottom: spacing.xs,
  },
  sectionLabel: {},
  newDirectMessageButton: {
    width: 28,
    height: 28,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  conversationRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: 56,
    paddingHorizontal: spacing.md,
    borderRadius: radii.sm,
    marginHorizontal: spacing.xs,
  },
  conversationActive: {
    backgroundColor: colors.iconButtonPress,
  },
  conversationHover: {
    backgroundColor: colors.iconButtonHover,
  },
  rowPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  conversationText: {
    flex: 1,
    gap: 2,
  },
  conversationNameHover: {
    color: colors.textPrimary,
  },
  conversationPreviewHover: {
    color: colors.textPrimary,
  },
  badge: {
    backgroundColor: colors.danger,
    borderRadius: radii.sm,
    paddingHorizontal: spacing.xs,
    minWidth: 20,
    alignItems: 'center',
  },
  badgeText: {
    fontSize: 11,
  },
});
