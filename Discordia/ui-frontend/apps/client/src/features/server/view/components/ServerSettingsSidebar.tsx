import {StyleSheet, View, Pressable} from 'react-native';

import {
  CustomScroll,
  Icon,
  colors,
  spacing,
  radii,
  IconName,
  Text,
} from '@discordia/design-system';
import {BackButton} from '../../../../shared/components/BackButton';
import {PanelHeader} from '../../../../shared/components/PanelHeader';
import {useRouter} from 'expo-router';
import {useIsCompactLayout} from '../../../../shared/layout/useIsCompactLayout';

import type {ServerDetail, ServerSettingsTab} from '../../model/ServerModel';

type ServerSettingsSidebarProps = {
  server: ServerDetail;
  /** Secciones que el usuario puede abrir; las demás no se renderizan. */
  visibleTabs: ServerSettingsTab[];
  activeTab: ServerSettingsTab;
  onTabChange: (tab: ServerSettingsTab) => void;
  disabled: boolean;
};

export function ServerSettingsSidebar({
  server,
  visibleTabs,
  activeTab,
  onTabChange,
  disabled,
}: ServerSettingsSidebarProps) {
  const router = useRouter();
  const isCompact = useIsCompactLayout();
  const allTabs: {
    id: ServerSettingsTab;
    icon: IconName;
    title: string;
    subtitle: string;
    destructive?: boolean;
    disabled?: boolean;
  }[] = [
    {
      id: 'edit',
      icon: 'edit',
      title: 'Editar servidor',
      subtitle: 'Nombre, descripción y foto',
    },
    {
      id: 'roles',
      icon: 'groups',
      title: 'Administrar roles',
      subtitle: 'Crear, editar y asignar roles',
    },
    {
      id: 'members',
      icon: 'person',
      title: 'Miembros',
      subtitle: 'Ver y gestionar miembros',
    },
    {
      id: 'invites',
      icon: 'add',
      title: 'Invitaciones',
      subtitle: 'Crear, listar y revocar enlaces',
    },
    {
      id: 'bans',
      icon: 'errorOutline',
      title: 'Baneos',
      subtitle: 'Gestionar usuarios baneados',
    },
    {
      id: 'blocked-words',
      icon: 'eyeSlashed',
      title: 'Palabras prohibidas',
      subtitle: 'Bloquear mensajes con ciertas palabras',
    },
    {
      id: 'audit-log',
      icon: 'checkCircle',
      title: 'Registro de auditoría',
      subtitle: 'Historial de acciones de moderación',
    },
    {
      id: 'reports',
      icon: 'errorOutline',
      title: 'Reportes',
      subtitle: 'Revisar el contenido reportado',
    },
    {
      id: 'emojis',
      icon: 'emoji',
      title: 'Emojis',
      subtitle: 'Cargar y eliminar emojis propios',
    },
    {
      id: 'delete',
      icon: 'delete',
      title: 'Eliminar servidor',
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
          Ajustes
        </Text>
      </PanelHeader>

      <View style={styles.serverHeader}>
        <View style={[styles.serverAvatar, {backgroundColor: server.color}]}>
          <Text variant="title" style={styles.serverAvatarLabel}>
            {server.label}
          </Text>
        </View>
        <View style={styles.serverInfo}>
          <Text variant="title" numberOfLines={1}>
            {server.name}
          </Text>
          <Text variant="muted">ID: {server.id}</Text>
        </View>
      </View>

      <CustomScroll
        style={styles.tabsScroll}
        contentContainerStyle={styles.tabsContainer}
        testID="settings-tabs">
        {tabs.map(tab => (
          <Pressable
            key={tab.id}
            accessibilityRole="button"
            accessibilityLabel={tab.title}
            accessibilityState={{
              selected: activeTab === tab.id,
              disabled: disabled || tab.disabled,
            }}
            onPress={() => !tab.disabled && onTabChange(tab.id)}
            disabled={disabled || tab.disabled}
            style={({pressed, hovered}) => [
              styles.tab,
              activeTab === tab.id && styles.tabActive,
              tab.destructive && styles.tabDestructive,
              tab.disabled && styles.tabDisabled,
              pressed && !disabled && !tab.disabled && styles.tabPressed,
              hovered &&
                !disabled &&
                !tab.disabled &&
                activeTab !== tab.id &&
                styles.tabHovered,
              disabled && styles.tabDisabled,
            ]}
            testID={`settings-tab-${tab.id}`}>
            <View
              style={[
                styles.tabIcon,
                tab.destructive ? styles.tabIconDestructive : null,
                activeTab === tab.id ? styles.tabIconActive : null,
                tab.disabled && styles.tabIconDisabled,
              ]}>
              <Icon
                name={tab.icon}
                color={
                  disabled || tab.disabled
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
      </CustomScroll>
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
  serverHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
  },
  serverAvatar: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
  serverAvatarLabel: {
    color: colors.accentText,
    fontWeight: '700',
    fontSize: 16,
  },
  serverInfo: {
    flex: 1,
    minWidth: 0,
  },
  tabsScroll: {
    flex: 1,
  },
  tabsContainer: {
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
