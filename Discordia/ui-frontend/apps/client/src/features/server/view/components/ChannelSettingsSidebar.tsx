import {StyleSheet, View, Pressable} from 'react-native';
import {useRouter} from 'expo-router';

import {
  Icon,
  colors,
  spacing,
  radii,
  IconName,
  Text,
} from '@discordia/design-system';
import {BackButton} from '../../../../shared/components/BackButton';
import {PanelHeader} from '../../../../shared/components/PanelHeader';
import {useIsCompactLayout} from '../../../../shared/layout/useIsCompactLayout';

import type {Channel, ChannelSettingsTab} from '../../model/ServerModel';

type ChannelSettingsSidebarProps = {
  channel: Channel;
  /** Pestañas que el usuario puede abrir; las demás no se renderizan. */
  visibleTabs: ChannelSettingsTab[];
  activeTab: ChannelSettingsTab;
  onTabChange: (tab: ChannelSettingsTab) => void;
  disabled: boolean;
};

/** Icono del encabezado según el tipo de canal (texto, anuncio o voz). */
function channelKindIcon(kind: Channel['kind']): IconName {
  if (kind === 'voice') {
    return 'channelVoice';
  }
  if (kind === 'announcement') {
    return 'channelAnnouncement';
  }
  return 'channelText';
}

export function ChannelSettingsSidebar({
  channel,
  visibleTabs,
  activeTab,
  onTabChange,
  disabled,
}: ChannelSettingsSidebarProps) {
  const router = useRouter();
  const isCompact = useIsCompactLayout();
  const allTabs: {
    id: ChannelSettingsTab;
    icon: IconName;
    title: string;
    subtitle: string;
    destructive?: boolean;
  }[] = [
    {
      id: 'edit',
      icon: 'edit',
      title: 'Editar canal',
      subtitle: 'Nombre y tema',
    },
    {
      id: 'permissions',
      icon: 'groups',
      title: 'Permisos',
      subtitle: 'Roles y permisos del canal',
    },
    {
      id: 'delete',
      icon: 'delete',
      title: 'Eliminar canal',
      subtitle: 'Esta acción no se puede deshacer',
      destructive: true,
    },
  ];
  const tabs = allTabs.filter(tab => visibleTabs.includes(tab.id));

  return (
    <View style={[styles.sidebar, isCompact && styles.sidebarMobile]}>
      <PanelHeader>
        <BackButton
          accessibilityLabel="Volver"
          // Sin pantalla anterior (refresco directo en la URL) GO_BACK no lo
          // maneja ningún navigator: cae en home como hace setup-pin.
          onPress={() => {
            if (router.canGoBack()) {
              router.back();
            } else {
              router.replace('/home');
            }
          }}
        />
        <Text variant="body" style={styles.headerText}>
          Ajustes del canal
        </Text>
      </PanelHeader>

      <View style={styles.channelHeader}>
        <View style={styles.channelAvatar}>
          <Icon
            name={channelKindIcon(channel.kind)}
            color={colors.accentText}
            width={24}
            height={24}
          />
        </View>
        <View style={styles.channelInfo}>
          <Text variant="title" numberOfLines={1}>
            {channel.name}
          </Text>
          <Text variant="muted">ID: {channel.id}</Text>
        </View>
      </View>

      <View style={styles.tabsContainer}>
        {tabs.map(tab => (
          <Pressable
            key={tab.id}
            accessibilityRole="button"
            accessibilityLabel={tab.title}
            accessibilityState={{selected: activeTab === tab.id, disabled}}
            onPress={() => onTabChange(tab.id)}
            disabled={disabled}
            style={({pressed, hovered}) => [
              styles.tab,
              activeTab === tab.id && styles.tabActive,
              tab.destructive && styles.tabDestructive,
              pressed && !disabled && styles.tabPressed,
              hovered && !disabled && activeTab !== tab.id && styles.tabHovered,
              disabled && styles.tabDisabled,
            ]}
            testID={`channel-settings-tab-${tab.id}`}>
            <View
              style={[
                styles.tabIcon,
                tab.destructive ? styles.tabIconDestructive : null,
                activeTab === tab.id ? styles.tabIconActive : null,
                disabled && styles.tabIconDisabled,
              ]}>
              <Icon
                name={tab.icon}
                color={
                  disabled
                    ? colors.textMuted
                    : activeTab === tab.id
                      ? tab.destructive
                        ? colors.danger
                        : colors.textPrimary
                      : tab.destructive
                        ? colors.danger
                        : colors.accent
                }
                width={20}
                height={20}
              />
            </View>
            <View style={styles.tabText}>
              <Text
                variant="body"
                style={[
                  activeTab === tab.id ? styles.tabTitleActive : null,
                  tab.destructive ? styles.tabTitleDestructive : null,
                  disabled && styles.tabTextDisabled,
                ]}>
                {tab.title}
              </Text>
              <Text variant="muted" style={styles.tabSubtitle}>
                {tab.subtitle}
              </Text>
            </View>
          </Pressable>
        ))}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  sidebar: {
    width: 260,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.card,
    borderRightWidth: 1,
    borderRightColor: colors.divider,
    display: 'flex',
    flexDirection: 'column',
  },
  // En compacto el ancho fijo no se resetea solo: hay que anularlo y crecer
  // con flex para ocupar lo que resta (mismo override que ServerSettingsSidebar).
  sidebarMobile: {
    width: undefined,
    flexGrow: 1,
    flexShrink: 1,
    borderRightWidth: 0,
  },
  headerText: {
    flex: 1,
    fontWeight: '700',
  },
  channelHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
  },
  channelAvatar: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: colors.accent,
  },
  channelInfo: {
    flex: 1,
    minWidth: 0,
  },
  tabsContainer: {
    flex: 1,
    padding: spacing.sm,
    gap: spacing.xs,
  },
  tab: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderRadius: radii.md,
    minHeight: 56,
  },
  tabActive: {
    backgroundColor: colors.accent,
  },
  tabDestructive: {
    backgroundColor: colors.dangerSurface,
  },
  tabPressed: {
    opacity: 0.8,
  },
  tabHovered: {
    backgroundColor: colors.iconButtonHover,
  },
  tabDisabled: {
    opacity: 0.5,
  },
  tabIcon: {
    width: 40,
    height: 40,
    borderRadius: 20,
    backgroundColor: colors.input,
    alignItems: 'center',
    justifyContent: 'center',
  },
  tabIconDestructive: {
    backgroundColor: colors.dangerSurface,
  },
  tabIconActive: {
    backgroundColor: colors.accentText,
  },
  tabIconDisabled: {
    backgroundColor: colors.input,
  },
  tabText: {
    flex: 1,
    minWidth: 0,
    gap: 2,
  },
  tabTitleActive: {
    color: colors.accentText,
    fontWeight: '600',
  },
  tabTitleDestructive: {
    color: colors.danger,
  },
  tabSubtitle: {
    fontSize: 12,
  },
  tabTextDisabled: {
    color: colors.textMuted,
  },
});
