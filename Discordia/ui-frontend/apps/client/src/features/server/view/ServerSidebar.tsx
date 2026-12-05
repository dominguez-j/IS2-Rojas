import {
  WindowedScroll,
  type ListWindow,
} from '../../../shared/components/WindowedScroll';
import type {WindowDirection} from '../../../shared/cache/SlidingWindow';
import {SERVER_LIST_CACHE_LIMITS} from '../../../shared/cache/serverListCacheLimits';
import {
  StyleSheet,
  TouchableOpacity,
  View,
  useWindowDimensions,
} from 'react-native';

import {
  Avatar,
  DiscordiaMascot,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import {formatMentionCount, mentionCountLabel} from '../model/MessageMentions';
import type {ServerSummary} from '../model/ServerModel';

const RAIL_WIDTH = 72;
const RAIL_WIDTH_MOBILE = 88;
const AVATAR_SIZE = 48;
const UNREAD_PILL_HEIGHT = 8;

export function ServerSidebar({
  servers,
  serverWindow,
  loading,
  onWindow,
  activeServerId,
  isHomeActive,
  onSelectServer,
  onSelectHome,
  onCreateServer,
}: {
  servers: ServerSummary[];
  serverWindow?: ListWindow | null;
  loading?: boolean;
  onWindow?: (direction: WindowDirection) => Promise<void>;
  activeServerId: string | null;
  isHomeActive: boolean;
  onSelectServer: (serverId: string) => void;
  onSelectHome: () => void;
  onCreateServer: () => void;
}) {
  const {width: viewportWidth} = useWindowDimensions();
  const isMobile = viewportWidth < 520;

  return (
    <View style={[styles.rail, isMobile && styles.railMobile]}>
      <WindowedScroll
        testID="server-list"
        ids={servers.map(server => server.id)}
        window={serverWindow}
        loading={loading}
        move={onWindow}
        batchSize={SERVER_LIST_CACHE_LIMITS.WINDOW_BATCH_SLIDE}
        contentContainerStyle={styles.content}>
        {rowRef => (
          <>
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel="Inicio"
              onPress={onSelectHome}>
              <View
                style={[
                  styles.homeButton,
                  isHomeActive && styles.homeSelected,
                ]}>
                <DiscordiaMascot size={40} />
              </View>
            </TouchableOpacity>

            <View style={styles.divider} />

            {servers.map(server => {
              const selected = !isHomeActive && server.id === activeServerId;
              const mentionCount =
                server.mentionCount ?? (server.hasMention ? 1 : 0);
              return (
                <View key={server.id} ref={node => rowRef(server.id, node)}>
                  <TouchableOpacity
                    accessibilityRole="button"
                    accessibilityLabel={
                      mentionCount > 0
                        ? `Servidor ${server.name}, con ${mentionCountLabel(
                            mentionCount,
                          )} sin leer`
                        : server.hasUnread
                          ? `Servidor ${server.name}, con mensajes sin leer`
                          : `Servidor ${server.name}`
                    }
                    onPress={() => onSelectServer(server.id)}>
                    <View style={styles.avatarWrapper}>
                      {mentionCount > 0 && !selected ? (
                        <View
                          testID={`server-mention-${server.id}`}
                          style={styles.mentionBadge}>
                          <Text variant="hint" style={styles.mentionBadgeText}>
                            {formatMentionCount(mentionCount)}
                          </Text>
                        </View>
                      ) : server.hasUnread && !selected ? (
                        <View
                          testID={`server-unread-${server.id}`}
                          style={[
                            styles.unreadPill,
                            isMobile && styles.unreadPillMobile,
                          ]}
                        />
                      ) : null}
                      <Avatar
                        // En Android, al quitar el borde de seleccionado el ícono quedaba sin
                        // iniciales ni foto hasta volver a tocarlo: se monta de nuevo al cambiar.
                        key={selected ? 'selected' : 'idle'}
                        label={server.label}
                        color={server.color}
                        uri={server.photo}
                        crop={server.photoCrop}
                        selected={selected}
                      />
                    </View>
                  </TouchableOpacity>
                </View>
              );
            })}
          </>
        )}
      </WindowedScroll>
      <View style={styles.createFooter}>
        <TouchableOpacity
          accessibilityRole="button"
          accessibilityLabel="Agregar servidor"
          onPress={onCreateServer}>
          <View style={styles.addButton}>
            <Text variant="link" style={styles.addLabel}>
              +
            </Text>
          </View>
        </TouchableOpacity>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  rail: {
    width: RAIL_WIDTH,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.background,
    zIndex: 10,
  },
  railMobile: {
    width: RAIL_WIDTH_MOBILE,
  },
  scroll: {
    flex: 1,
    minHeight: 0,
  },
  content: {
    alignItems: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.md,
    paddingBottom: 48 + spacing.md * 2,
  },
  createFooter: {
    position: 'absolute',
    bottom: 0,
    left: 0,
    right: 0,
    zIndex: 1,
    alignItems: 'center',
    paddingVertical: spacing.md,
    backgroundColor: colors.background,
  },
  homeButton: {
    width: 48,
    height: 48,
    borderRadius: radii.md,
    backgroundColor: colors.card,
    alignItems: 'center',
    justifyContent: 'center',
  },
  homeSelected: {
    borderWidth: 2,
    borderColor: colors.textPrimary,
  },
  // Pastilla pegada al borde izquierdo del riel, centrada respecto del avatar.
  unreadPill: {
    position: 'absolute',
    left: -(RAIL_WIDTH - AVATAR_SIZE) / 2,
    top: (AVATAR_SIZE - UNREAD_PILL_HEIGHT) / 2,
    width: radii.sm,
    height: UNREAD_PILL_HEIGHT,
    borderTopRightRadius: radii.sm,
    borderBottomRightRadius: radii.sm,
    backgroundColor: colors.textPrimary,
  },
  unreadPillMobile: {
    left: -(RAIL_WIDTH_MOBILE - AVATAR_SIZE) / 2,
  },
  avatarWrapper: {
    position: 'relative',
  },
  mentionBadge: {
    position: 'absolute',
    right: -4,
    bottom: -4,
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    paddingHorizontal: 4,
    backgroundColor: colors.danger,
    borderWidth: 2,
    borderColor: colors.background,
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1,
  },
  mentionBadgeText: {
    color: colors.textPrimary,
    fontSize: 11,
    fontWeight: '700',
    lineHeight: 14,
  },
  divider: {
    width: 32,
    height: 1,
    backgroundColor: colors.divider,
  },
  addButton: {
    width: 48,
    height: 48,
    borderRadius: 24,
    borderWidth: 1,
    borderStyle: 'dashed',
    borderColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  addLabel: {
    fontSize: 20,
    lineHeight: 20,
    textAlign: 'center',
    width: '100%',
  },
});
