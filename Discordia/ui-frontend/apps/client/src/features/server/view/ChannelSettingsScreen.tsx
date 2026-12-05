import {useCallback, useState} from 'react';
import {StyleSheet, View} from 'react-native';
import {useRouter} from 'expo-router';

import {
  PrimaryButton,
  Screen,
  SecondaryButton,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

import {BackButton} from '../../../shared/components/BackButton';
import {PanelHeader} from '../../../shared/components/PanelHeader';
import {useIsCompactLayout} from '../../../shared/layout/useIsCompactLayout';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {ChannelRepository} from '../model/ChannelRepository';
import type {ServerRepository} from '../model/ServerRepository';
import {
  allowedChannelSettingsTabs,
  type ChannelSettingsTab,
} from '../model/ServerModel';
import {useChannelSettingsViewModel} from '../viewmodel/useChannelSettingsViewModel';
import {ChannelPermissionsContent} from './components/ChannelPermissionsContent';
import {ChannelSettingsSidebar} from './components/ChannelSettingsSidebar';
import {DeleteChannelContent} from './components/DeleteChannelContent';
import {EditChannelContent} from './components/EditChannelContent';

type SettingsTab = ChannelSettingsTab;

export function ChannelSettingsScreen({
  channelId,
  serverId,
  channelRepository,
  serverRepository,
  roleRepository,
  onDeleted,
  currentUsername,
}: {
  channelId: string;
  serverId: string;
  channelRepository: ChannelRepository;
  serverRepository: ServerRepository;
  roleRepository: RoleRepository;
  onDeleted: () => void;
  /** Username de la sesión actual: recorta los roles que quedan por encima en la jerarquía. */
  currentUsername?: string | null;
}) {
  const router = useRouter();
  const isCompact = useIsCompactLayout();
  const [mobileView, setMobileView] = useState<'menu' | 'content'>('menu');
  const [activeTab, setActiveTab] = useState<SettingsTab>('edit');
  const viewModel = useChannelSettingsViewModel({
    channelId,
    serverId,
    channelRepository,
    serverRepository,
    roleRepository,
    onDeleted,
    currentUsername,
  });

  const handleTabChange = useCallback(
    (tab: SettingsTab) => {
      setActiveTab(tab);
      if (isCompact) setMobileView('content');
    },
    [isCompact],
  );

  if (viewModel.isLoading) {
    return (
      <Screen>
        <View style={styles.screen} testID="channel-settings-loading">
          <View style={styles.loading}>
            <Text variant="muted">Cargando…</Text>
          </View>
        </View>
      </Screen>
    );
  }

  // Sin esto, un error de carga o un canal que ya no existe dejaban la pantalla en "Cargando…".
  if (viewModel.loadFailed || !viewModel.channel) {
    return (
      <Screen>
        <View style={styles.screen} testID="channel-settings-load-error">
          <View style={[styles.loading, styles.loadError]}>
            <Text variant="muted">
              {viewModel.loadFailed
                ? 'No se pudieron cargar los ajustes del canal.'
                : 'Este canal ya no existe.'}
            </Text>
            {viewModel.loadFailed ? (
              <PrimaryButton
                title="Reintentar"
                onPress={viewModel.reload}
                testID="channel-settings-retry"
              />
            ) : null}
            <SecondaryButton
              title="Volver"
              onPress={() =>
                router.canGoBack() ? router.back() : router.replace('/home')
              }
              testID="channel-settings-error-back"
            />
          </View>
        </View>
      </Screen>
    );
  }

  const channel = viewModel.channel;
  const isBusy = viewModel.isSaving || viewModel.isDeleting;
  // Solo se muestran las pestañas que el usuario puede usar: sin manage_channels ni
  // manage_roles el backend respondería 403 en cualquier guardado.
  const allowedTabs = allowedChannelSettingsTabs(viewModel.myPermissions);
  if (allowedTabs.length === 0) {
    return (
      <Screen>
        <View style={styles.screen} testID="channel-settings-forbidden">
          <View style={styles.loading}>
            <Text variant="muted">
              No tenés permisos para editar este canal.
            </Text>
          </View>
        </View>
      </Screen>
    );
  }
  const currentTab: ChannelSettingsTab = allowedTabs.includes(activeTab)
    ? activeTab
    : (allowedTabs[0] ?? activeTab);
  const allTabs: {id: ChannelSettingsTab; title: string}[] = [
    {id: 'edit', title: 'Editar canal'},
    {id: 'permissions', title: 'Permisos'},
    {id: 'delete', title: 'Eliminar canal'},
  ];
  const tabs = allTabs.filter(tab => allowedTabs.includes(tab.id));
  const sidebar = (
    <ChannelSettingsSidebar
      channel={channel}
      visibleTabs={allowedTabs}
      activeTab={currentTab}
      onTabChange={handleTabChange}
      disabled={isBusy}
    />
  );
  const content = (
    <View style={styles.content}>
      {currentTab === 'edit' ? (
        <EditChannelContent
          channel={channel}
          isSaving={viewModel.isSaving}
          onSave={viewModel.saveChannel}
          testID="channel-settings-edit-content"
        />
      ) : null}
      {currentTab === 'permissions' ? (
        <ChannelPermissionsContent
          channel={channel}
          roles={viewModel.roles}
          isSaving={viewModel.isSaving}
          onLoadPermissions={viewModel.getRolePermissions}
          onOverridePermissions={viewModel.overrideRolePermissions}
          testID="channel-settings-permissions-content"
        />
      ) : null}
      {currentTab === 'delete' ? (
        <DeleteChannelContent
          channel={channel}
          isDeleting={viewModel.isDeleting}
          onConfirm={() => void viewModel.deleteChannel()}
          testID="channel-settings-delete-content"
        />
      ) : null}
    </View>
  );

  if (isCompact) {
    return (
      <Screen>
        <View style={styles.screen} testID="channel-settings-screen">
          {mobileView === 'menu' ? (
            sidebar
          ) : (
            <>
              <PanelHeader>
                <BackButton
                  accessibilityLabel="Volver a ajustes"
                  onPress={() => setMobileView('menu')}
                />
                <Text variant="body" style={styles.headerText}>
                  {tabs.find(tab => tab.id === currentTab)?.title ?? 'Ajustes'}
                </Text>
              </PanelHeader>
              {content}
            </>
          )}
        </View>
      </Screen>
    );
  }

  return (
    <Screen>
      <View style={styles.screen} testID="channel-settings-screen">
        <View style={styles.splitContainer}>
          {sidebar}
          {content}
        </View>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  screen: {flex: 1, backgroundColor: colors.background},
  loading: {flex: 1, alignItems: 'center', justifyContent: 'center'},
  loadError: {gap: spacing.md, padding: spacing.lg},
  splitContainer: {flex: 1, flexDirection: 'row'},
  content: {flex: 1, backgroundColor: colors.background},
  headerText: {flex: 1, fontWeight: '700'},
});
