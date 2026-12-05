import {serverChannelsCache} from '../shared/cache/defaultServerChannelsCache';
import {serverMembersCache} from '../shared/cache/defaultServerMembersCache';
import {useLocalSearchParams, useRouter} from 'expo-router';
import {useCallback, useEffect, useMemo, useState} from 'react';
import {StyleSheet, View} from 'react-native';

import {useAuth} from '@discordia/auth';
import {
  PrimaryButton,
  Screen,
  SecondaryButton,
  Text,
  colors,
  spacing,
  useToast,
} from '@discordia/design-system';
import {describeApiError} from '../shared/errors/describeApiError';
import {useIsCompactLayout} from '../shared/layout/useIsCompactLayout';
import {BackButton} from '../shared/components/BackButton';
import {PanelHeader} from '../shared/components/PanelHeader';
import {usePublicProfiles} from '../shared/profile/ProfileProvider';

import {HttpMessageRepository} from '../features/server/data/HttpMessageRepository';
import {HttpServerRepository} from '../features/server/data/HttpServerRepository';
import {useMessagingSocket} from '../shared/realtime/RealtimeProvider';
import {MockMessageRepository} from '../features/server/data/MockMessageRepository';
import {HttpRoleRepository} from '../features/roles/data/HttpRoleRepository';
import {HttpServerInvitationRepository} from '../features/inviteServer/data/HttpServerInvitationRepository';
import {HttpOwnershipTransferRepository} from '../features/transferOwnership/data/HttpOwnershipTransferRepository';
import type {
  ServerDetail,
  ServerSettingsTab,
} from '../features/server/model/ServerModel';
import {allowedServerSettingsTabs} from '../features/server/model/ServerModel';
import type {EditServerInput} from '../features/server/model/EditServerForm';
import type {Role} from '../features/roles/model/RoleModel';

import {ServerSettingsSidebar} from '../features/server/view/components/ServerSettingsSidebar';
import {EditServerContent} from '../features/server/view/components/EditServerContent';
import {RolesContent} from '../features/server/view/components/RolesContent';
import {MembersContent} from '../features/server/view/components/MembersContent';
import {BansContent} from '../features/server/view/components/BansContent';
import {BlockedWordsContent} from '../features/server/view/components/BlockedWordsContent';
import {AuditLogContent} from '../features/server/view/components/AuditLogContent';
import {ReportsContent} from '../features/server/view/components/ReportsContent';
import {InvitesContent} from '../features/server/view/components/InvitesContent';
import {DeleteServerContent} from '../features/server/view/components/DeleteServerContent';
import {HttpServerEmojiRepository} from '../features/serverEmojis/data/HttpServerEmojiRepository';
import {HttpServerIconRepository} from '../features/serverIcons/data/HttpServerIconRepository';
import {useServerIconSettings} from '../features/serverIcons/viewmodel/useServerIconSettings';
import {pickEmojiImage} from '../features/serverEmojis/data/pickEmojiImage';
import {EmojisContent} from '../features/serverEmojis/view/EmojisContent';

/**
 * Ruta de ajustes del servidor: editar, eliminar, administrar roles y miembros.
 * Layout de panel dividido: sidebar izquierdo + contenido derecho.
 */
export default function ServerSettingsRoute() {
  const router = useRouter();
  const {apiClient, username} = useAuth();
  const publicProfiles = usePublicProfiles();
  const {serverId, tab: initialTab} = useLocalSearchParams<{
    serverId?: string;
    tab?: string;
  }>();
  const isCompact = useIsCompactLayout();
  const [mobileView, setMobileView] = useState<'menu' | 'content'>(
    initialTab === 'delete' ? 'content' : 'menu',
  );

  const messagingSocket = useMessagingSocket();

  const serverRepository = useMemo(
    () =>
      new HttpServerRepository(
        apiClient,
        new HttpMessageRepository(
          apiClient,
          messagingSocket,
          new MockMessageRepository(),
          username,
        ),
        username,
        publicProfiles,
        username ? serverMembersCache.forAccount(username) : null,
        username ? serverChannelsCache.forAccount(username) : null,
      ),
    [apiClient, messagingSocket, username, publicProfiles],
  );

  const roleRepository = useMemo(
    () => new HttpRoleRepository(apiClient),
    [apiClient],
  );

  const listMembers = useCallback(
    (serverId: string) => serverRepository.listServerMembers(serverId),
    [serverRepository],
  );

  const invitationRepository = useMemo(
    () => new HttpServerInvitationRepository(apiClient),
    [apiClient],
  );

  const emojiRepository = useMemo(
    () => new HttpServerEmojiRepository(apiClient),
    [apiClient],
  );

  const iconRepository = useMemo(
    () => new HttpServerIconRepository(apiClient),
    [apiClient],
  );
  const {icon: serverIcon, apply: applyIconChange} = useServerIconSettings(
    iconRepository,
    typeof serverId === 'string' ? serverId : null,
  );

  const ownershipTransferRepository = useMemo(
    () => new HttpOwnershipTransferRepository(apiClient),
    [apiClient],
  );

  // `tab=delete` llega desde "Abandonar servidor" cuando quien sale es el propietario.
  const [activeTab, setActiveTab] = useState<ServerSettingsTab>(
    initialTab === 'delete' ? 'delete' : 'edit',
  );
  const [isDeletingServer, setIsDeletingServer] = useState(false);
  const [isSavingServer, setIsSavingServer] = useState(false);
  const [isLoadingServer] = useState(() => typeof serverId !== 'string');
  const [serverDetail, setServerDetail] = useState<ServerDetail | null>(null);
  const [serverLoadFailed, setServerLoadFailed] = useState(false);
  const [serverReloadToken, setServerReloadToken] = useState(0);
  const {showToast} = useToast();
  const [roles, setRoles] = useState<Role[]>([]);

  // Cargar roles para el selector de rol por defecto en la pestaña de edición
  useEffect(() => {
    if (typeof serverId !== 'string') {
      return;
    }

    let cancelled = false;

    (async () => {
      try {
        const list = await roleRepository.listRoles(serverId);
        if (!cancelled) {
          setRoles(list);
        }
      } catch {
        // Sin roles no se muestra el selector
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [roleRepository, serverId]);

  // Cargar detalle del servidor
  useEffect(() => {
    if (typeof serverId !== 'string') {
      return;
    }

    let cancelled = false;

    (async () => {
      try {
        const detail = await serverRepository.getServerDetail(serverId);
        if (!cancelled) {
          setServerDetail(detail);
          setServerLoadFailed(false);
        }
      } catch {
        // Sin esto la pantalla quedaba en "Cargando…" para siempre: se ofrece reintentar.
        if (!cancelled) {
          setServerLoadFailed(true);
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [serverRepository, serverId, serverReloadToken]);

  const retryServerLoad = useCallback(() => {
    setServerLoadFailed(false);
    setServerReloadToken(token => token + 1);
  }, []);

  const handleSaveServer = useCallback(
    async (input: EditServerInput): Promise<boolean> => {
      if (!serverDetail || typeof serverId !== 'string') return false;

      setIsSavingServer(true);
      try {
        const saved = await serverRepository.updateServer(serverDetail.id, {
          name: input.name,
          description: input.description,
          ...(input.defaultRoleId !== undefined
            ? {defaultRoleId: input.defaultRoleId}
            : {}),
        });

        if (saved) {
          setServerDetail(await serverRepository.getServerDetail(serverId));
          // El nombre ya quedó guardado: un problema con el ícono se avisa aparte.
          if (input.iconChange) {
            const result = await applyIconChange(input.iconChange);
            if (result.status === 'failed') {
              showToast({message: result.message, testID: 'server-icon-error'});
            } else if (result.status === 'pending') {
              showToast({
                tone: 'success',
                message:
                  'Estamos validando la imagen. El ícono se actualiza en unos segundos.',
                testID: 'server-icon-pending',
              });
            }
          }
          return true;
        }
        return false;
      } finally {
        setIsSavingServer(false);
      }
    },
    [serverRepository, serverDetail, serverId, applyIconChange, showToast],
  );

  const handleConfirmDeleteServer = useCallback(async () => {
    if (!serverDetail || typeof serverId !== 'string') return;

    setIsDeletingServer(true);
    try {
      await serverRepository.deleteServer(serverDetail.id);
    } catch (caught) {
      // Si falla, el botón no puede quedar en "eliminando" para siempre.
      setIsDeletingServer(false);
      showToast({
        tone: 'error',
        message: describeApiError(
          caught,
          'No se pudo eliminar el servidor. Intentá de nuevo.',
        ),
        testID: 'server-delete-error',
      });
      return;
    }
    setIsDeletingServer(false);

    router.replace('/home');
  }, [serverRepository, serverDetail, router, serverId, showToast]);

  if (typeof serverId !== 'string') {
    return null;
  }

  if (serverLoadFailed && !serverDetail) {
    return (
      <View style={styles.screen} testID="server-settings-load-error">
        <View style={[styles.loading, styles.loadError]}>
          <Text variant="muted">
            No se pudieron cargar los ajustes del servidor.
          </Text>
          <PrimaryButton
            title="Reintentar"
            onPress={retryServerLoad}
            testID="server-settings-retry"
          />
          <SecondaryButton
            title="Volver"
            onPress={() =>
              router.canGoBack() ? router.back() : router.replace('/home')
            }
            testID="server-settings-error-back"
          />
        </View>
      </View>
    );
  }

  if (isLoadingServer || !serverDetail) {
    return (
      <View style={styles.screen} testID="server-settings-loading">
        <View style={styles.loading}>
          <Text variant="muted">Cargando…</Text>
        </View>
      </View>
    );
  }

  const isBusy = isSavingServer || isDeletingServer;

  // Solo se muestran las secciones que el usuario puede usar: el backend respondería 403 al
  // guardar. Los permisos salen del detalle (`myPermissions`), no de la lista de roles.
  const isOwner = serverDetail.ownerUsername === username;
  const allowedTabs = allowedServerSettingsTabs(
    serverDetail.myPermissions,
    isOwner,
  );
  // La pestaña pedida por URL puede quedar oculta (p. ej. `tab=delete` sin ser propietario):
  // se cae en la primera permitida.
  const currentTab: ServerSettingsTab = allowedTabs.includes(activeTab)
    ? activeTab
    : (allowedTabs[0] ?? activeTab);

  const allTabs: {id: ServerSettingsTab; title: string}[] = [
    {id: 'edit', title: 'Editar servidor'},
    {id: 'roles', title: 'Administrar roles'},
    {id: 'members', title: 'Miembros'},
    {id: 'invites', title: 'Invitaciones'},
    {id: 'bans', title: 'Baneos'},
    {id: 'blocked-words', title: 'Palabras prohibidas'},
    {id: 'audit-log', title: 'Registro de auditoría'},
    {id: 'reports', title: 'Reportes'},
    {id: 'emojis', title: 'Emojis'},
    {id: 'delete', title: 'Eliminar servidor'},
  ];
  const tabs = allTabs.filter(tab => allowedTabs.includes(tab.id));

  const handleTabChange = (tab: ServerSettingsTab) => {
    setActiveTab(tab);
    if (isCompact) {
      setMobileView('content');
    }
  };

  const handleBackToMenu = () => {
    setMobileView('menu');
  };

  // Todas las secciones comparten el mismo ancho y quedan centradas, así el título no salta al
  // cambiar de pestaña. Roles muestra lista y editor lado a lado, y necesita más.
  const content = (
    <View style={styles.content}>
      <View
        style={[
          styles.section,
          currentTab === 'roles' ? styles.sectionWide : null,
        ]}>
        {currentTab === 'edit' && (
          <EditServerContent
            server={serverDetail}
            isSaving={isSavingServer}
            onSave={handleSaveServer}
            roles={roles}
            icon={serverIcon}
            testID="settings-edit-content"
          />
        )}
        {currentTab === 'roles' && (
          <RolesContent
            server={serverDetail}
            repository={roleRepository}
            listMembers={listMembers}
            onExit={isCompact ? handleBackToMenu : undefined}
            testID="settings-roles-content"
          />
        )}
        {currentTab === 'members' && (
          <MembersContent
            server={serverDetail}
            repository={serverRepository}
            currentUsername={username}
            roles={roles}
            transferRepository={ownershipTransferRepository}
            testID="settings-members-content"
          />
        )}
        {currentTab === 'invites' && (
          <InvitesContent
            serverId={serverDetail.id}
            serverName={serverDetail.name}
            repository={invitationRepository}
            testID="settings-invites-content"
          />
        )}
        {currentTab === 'bans' && (
          <BansContent
            serverId={serverDetail.id}
            repository={serverRepository}
            testID="settings-bans-content"
          />
        )}
        {currentTab === 'blocked-words' && (
          <BlockedWordsContent
            serverId={serverDetail.id}
            repository={serverRepository}
            testID="settings-blocked-words-content"
          />
        )}
        {currentTab === 'audit-log' && (
          <AuditLogContent
            serverId={serverDetail.id}
            repository={serverRepository}
            testID="settings-audit-log-content"
          />
        )}
        {currentTab === 'reports' && (
          <ReportsContent
            serverId={serverDetail.id}
            repository={serverRepository}
            testID="settings-reports-content"
            myPermissions={serverDetail.myPermissions}
            isOwner={isOwner}
            currentUsername={username}
            roles={roles}
          />
        )}
        {currentTab === 'emojis' && (
          <EmojisContent
            serverId={serverDetail.id}
            repository={emojiRepository}
            pickImage={pickEmojiImage}
            testID="settings-emojis-content"
          />
        )}
        {currentTab === 'delete' && (
          <DeleteServerContent
            server={serverDetail}
            isDeleting={isDeletingServer}
            onConfirm={handleConfirmDeleteServer}
            testID="settings-delete-content"
          />
        )}
      </View>
    </View>
  );

  const sidebar = (
    <ServerSettingsSidebar
      server={serverDetail}
      visibleTabs={allowedTabs}
      activeTab={currentTab}
      onTabChange={handleTabChange}
      disabled={isBusy}
    />
  );

  if (isCompact) {
    if (mobileView === 'menu') {
      return (
        <Screen>
          <View style={styles.screen} testID="server-settings-screen">
            {sidebar}
          </View>
        </Screen>
      );
    }

    return (
      <Screen>
        <View style={styles.screen} testID="server-settings-screen">
          {/* La solapa de roles trae su propia cabecera porque su navegación es de
              dos niveles (lista → formulario); el resto solo necesita volver al menú. */}
          {currentTab !== 'roles' && (
            <PanelHeader>
              <BackButton
                accessibilityLabel="Volver a ajustes"
                onPress={handleBackToMenu}
              />
              <Text variant="body" style={styles.headerText}>
                {tabs.find(t => t.id === currentTab)?.title ?? 'Ajustes'}
              </Text>
            </PanelHeader>
          )}
          {content}
        </View>
      </Screen>
    );
  }

  return (
    <Screen>
      <View style={styles.screen} testID="server-settings-screen">
        <View style={styles.splitContainer}>
          {sidebar}
          {content}
        </View>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    backgroundColor: colors.background,
  },
  loadError: {
    gap: spacing.md,
    padding: spacing.lg,
  },
  loading: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  splitContainer: {
    flex: 1,
    flexDirection: 'row',
  },
  content: {
    flex: 1,
    backgroundColor: colors.background,
  },
  section: {
    flex: 1,
    width: '100%',
    maxWidth: 800,
    alignSelf: 'center',
  },
  sectionWide: {
    maxWidth: 1100,
  },
  headerText: {
    flex: 1,
    fontWeight: '700',
  },
});
