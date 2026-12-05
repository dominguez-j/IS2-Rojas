import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import {useState} from 'react';
import {
  Pressable,
  // Solo para el strip horizontal de tabs: CustomScroll es vertical (indicador
  // y `automaticallyAdjustKeyboardInsets` son del eje vertical), así que el
  // scroll lateral legitimo sigue usando el de react-native.
  // eslint-disable-next-line no-restricted-imports
  ScrollView,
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
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import type {DirectMessageConversation} from '../../server/model/ServerModel';
import type {AvailabilityGroup, FriendsTab} from '../model/HomeModel';
import {availabilityTab} from '../model/HomeModel';
import {BackButton} from '../../../shared/components/BackButton';
import {getStateColor, presentedState} from '../../../shared/utils/memberState';
import {usePresenceStatuses} from '../../../shared/realtime/RealtimeProvider';
import {usePublicProfileSummaries} from '../../../shared/profile/ProfileProvider';

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

const TABS: {id: FriendsTab; label: string}[] = [
  {id: 'all', label: 'Todos'},
  {id: 'online', label: 'En línea'},
  {id: 'busy', label: 'Ocupado'},
  {id: 'idle', label: 'Ausente'},
];

/** Secciones de la lista, en el mismo orden que los tabs y sin "Todos". */
const SECTION_ORDER: {
  id: AvailabilityGroup;
  label: string;
}[] = [
  {id: 'online', label: 'EN LÍNEA'},
  {id: 'busy', label: 'OCUPADOS'},
  {id: 'idle', label: 'AUSENTES'},
  {id: 'offline', label: 'DESCONECTADOS'},
];

export function FriendsPanel({
  directMessages,
  activeConversationId,
  activeTab,
  onSelectTab,
  onBack,
  onSelectConversation,
  onToggleActivity,
  activityVisible = false,
}: {
  directMessages: DirectMessageConversation[];
  activeConversationId: string | null;
  activeTab: FriendsTab;
  onSelectTab: (tab: FriendsTab) => void;
  onBack?: () => void;
  onSelectConversation: (conversationId: string) => void;
  onToggleActivity?: () => void;
  activityVisible?: boolean;
}) {
  const [searchQuery, setSearchQuery] = useState('');
  const [searchFocused, setSearchFocused] = useState(false);
  const [hoveredConversationId, setHoveredConversationId] = useState<
    string | null
  >(null);
  const publicProfiles = usePublicProfileSummaries(
    directMessages.map(conversation => conversation.username),
  );

  const presence = usePresenceStatuses(
    directMessages.map(conversation => conversation.username),
  );

  const displayedConversations = directMessages.map(conversation => {
    const withProfile = applyPublicProfileSummary(
      conversation,
      conversation.username
        ? publicProfiles[conversation.username.toLowerCase()]
        : null,
    );
    return {
      ...withProfile,
      state: presentedState(
        withProfile.state,
        conversation.username
          ? presence.get(conversation.username.toLowerCase())
          : undefined,
      ),
    };
  });
  const query = searchQuery.trim().toLowerCase();
  const matchesQuery = (conversation: DirectMessageConversation) =>
    !query || conversation.name.toLowerCase().includes(query);

  const sections = SECTION_ORDER.map(section => ({
    ...section,
    conversations: displayedConversations.filter(
      conversation =>
        availabilityTab(conversation) === section.id &&
        matchesQuery(conversation),
    ),
  }))
    .filter(section => activeTab === 'all' || section.id === activeTab)
    .filter(section => section.conversations.length > 0);

  const totalResults = sections.reduce(
    (total, section) => total + section.conversations.length,
    0,
  );

  return (
    <View style={styles.container}>
      <View style={styles.header}>
        <View style={styles.titleRow}>
          {onBack ? (
            <BackButton
              onPress={onBack}
              accessibilityLabel="Volver a los mensajes"
            />
          ) : null}
          <Text variant="body" style={styles.title}>
            Amigos
          </Text>
          {onToggleActivity ? (
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel={
                activityVisible ? 'Ocultar actividad' : 'Mostrar actividad'
              }
              accessibilityState={{selected: activityVisible}}
              style={styles.activityButton}
              onPress={onToggleActivity}>
              <Icon
                name="eye"
                color={activityVisible ? colors.textPrimary : colors.textMuted}
                width={20}
                height={20}
              />
            </TouchableOpacity>
          ) : null}
        </View>
        <ScrollView
          horizontal
          showsHorizontalScrollIndicator={false}
          style={styles.tabs}
          contentContainerStyle={styles.tabsContent}>
          {TABS.map(tab => (
            <TouchableOpacity
              key={tab.id}
              accessibilityRole="tab"
              accessibilityState={{selected: activeTab === tab.id}}
              accessibilityLabel={`Filtrar por ${tab.label}`}
              style={styles.tab}
              onPress={() => onSelectTab(tab.id)}>
              <Text variant={activeTab === tab.id ? 'body' : 'muted'}>
                {tab.label}
              </Text>
            </TouchableOpacity>
          ))}
        </ScrollView>
      </View>

      <View style={styles.searchShell}>
        <View
          testID="friends-search-shell"
          style={[
            styles.searchBox,
            searchFocused ? styles.searchBoxFocused : null,
          ]}>
          <TextInput
            testID="friends-search"
            accessibilityLabel="Buscar en amigos"
            style={[styles.searchInput, noNativeFocusRing]}
            placeholder="Buscar"
            placeholderTextColor="transparent"
            underlineColorAndroid="transparent"
            value={searchQuery}
            onChangeText={setSearchQuery}
            onFocus={() => setSearchFocused(true)}
            onBlur={() => setSearchFocused(false)}
          />
          {searchQuery ? null : (
            <InputPlaceholder text="Buscar" style={styles.placeholder} />
          )}
        </View>
      </View>

      <CustomScroll
        testID="friends-panel-list"
        style={styles.listScroll}
        contentContainerStyle={styles.list}>
        {sections.map(section => (
          <View key={section.id} style={styles.section}>
            <Text variant="label" style={styles.sectionLabel}>
              {section.label} — {section.conversations.length}
            </Text>
            {section.conversations.map(conversation => {
              const active = conversation.id === activeConversationId;
              const hovered = hoveredConversationId === conversation.id;
              const summary = conversation.username
                ? publicProfiles[conversation.username.toLowerCase()]
                : undefined;

              return (
                <Pressable
                  key={conversation.id}
                  accessibilityRole="button"
                  accessibilityLabel={`Abrir conversación con ${conversation.name}`}
                  accessibilityState={{selected: active}}
                  style={({pressed}) => [
                    styles.row,
                    active ? styles.rowActive : null,
                    !active && hovered ? styles.rowHover : null,
                    pressed ? styles.rowPressed : null,
                  ]}
                  onPress={() => onSelectConversation(conversation.id)}
                  onHoverIn={() => setHoveredConversationId(conversation.id)}
                  onHoverOut={() => setHoveredConversationId(null)}>
                  <StateAvatar
                    label={conversation.initials}
                    color={summary?.fallbackColor ?? conversation.color}
                    uri={summary?.thumbnailUri ?? null}
                    crop={summary?.avatarCrop}
                    size={36}
                    stateColor={getStateColor(conversation.state)}
                    testID={`friends-panel-avatar-${conversation.id}`}
                    indicatorTestID={`friends-panel-state-${conversation.id}`}
                  />
                  <View style={styles.rowText}>
                    <Text
                      variant="body"
                      numberOfLines={1}
                      style={!active && hovered ? styles.textHover : undefined}>
                      {summary?.alias || conversation.name}
                    </Text>
                    <Text
                      variant="muted"
                      numberOfLines={1}
                      style={!active && hovered ? styles.textHover : undefined}>
                      {conversation.statusText ||
                        conversation.lastMessagePreview ||
                        'Sin mensajes'}
                    </Text>
                  </View>
                  <Icon
                    name="chevronRight"
                    color={
                      !active && hovered ? colors.textPrimary : colors.textMuted
                    }
                    width={18}
                    height={18}
                  />
                </Pressable>
              );
            })}
          </View>
        ))}

        {totalResults === 0 ? (
          <View style={styles.empty}>
            <Text variant="muted" style={styles.emptyText}>
              {/* Con búsqueda y filtro a la vez no sabemos cuál vació la lista: decir
                  "no coincide con la búsqueda" cuando la vació el filtro miente. */}
              {query && activeTab !== 'all'
                ? 'Ninguna conversación coincide con la búsqueda en este filtro'
                : query
                  ? 'Ninguna conversación coincide con la búsqueda'
                  : 'No hay conversaciones en este filtro'}
            </Text>
          </View>
        ) : null}
      </CustomScroll>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
  },
  header: {
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  titleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: 48,
    paddingRight: spacing.md,
  },
  title: {
    flex: 1,
    fontWeight: '700',
    paddingLeft: spacing.md,
  },
  tabs: {
    flexGrow: 0,
    height: minTouchTarget + spacing.sm,
  },
  tabsContent: {
    alignItems: 'center',
    gap: spacing.md,
    paddingHorizontal: spacing.md,
  },
  tab: {
    // Los tabs son el control más chico del panel y el que más se toca con el
    // pulgar en mobile: sin `minTouchTarget` quedan en ~24px de alto.
    minHeight: minTouchTarget,
    justifyContent: 'center',
    paddingHorizontal: spacing.xs,
  },
  activityButton: {
    width: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  searchShell: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  searchBox: {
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
  listScroll: {
    flex: 1,
    minHeight: 0,
  },
  list: {
    paddingTop: spacing.sm,
    paddingBottom: spacing.md,
    gap: spacing.lg,
  },
  section: {
    gap: spacing.xs,
  },
  sectionLabel: {
    paddingHorizontal: spacing.md,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: 56,
    paddingHorizontal: spacing.md,
    borderRadius: radii.sm,
    marginHorizontal: spacing.xs,
  },
  rowActive: {
    backgroundColor: colors.iconButtonPress,
  },
  rowHover: {
    backgroundColor: colors.iconButtonHover,
  },
  rowPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  rowText: {
    flex: 1,
    gap: 2,
    minWidth: 0,
  },
  textHover: {
    color: colors.textPrimary,
  },
  empty: {
    alignItems: 'center',
    padding: spacing.xl,
  },
  emptyText: {
    textAlign: 'center',
  },
});
