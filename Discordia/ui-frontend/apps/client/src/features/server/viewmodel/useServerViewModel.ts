import {useServerMembers} from './useServerMembers';
import {useCallback, useEffect, useMemo, useRef, useState} from 'react';

import {
  type ServerDetail,
  type ServerSummary,
  findChannel,
  firstChannel,
  groupMembersByRole,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import type {Role} from '../../roles/model/RoleModel';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {UserProfile} from '@discordia/contracts';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';
import {
  DEFAULT_CHANNEL_CATEGORY_ID,
  moveCategory,
  moveChannelToCategory,
  type CategoryDropPosition,
} from '../model/ChannelLayout';

export type ViewMode = 'home' | 'server';

const serverListRequests = new WeakMap<
  ServerRepository,
  Promise<ServerSummary[]>
>();

function listServersOnce(
  repository: ServerRepository,
): Promise<ServerSummary[]> {
  const existingRequest = serverListRequests.get(repository);
  if (existingRequest) return existingRequest;

  const request = Promise.resolve().then(() => repository.listServers());
  serverListRequests.set(repository, request);
  const clearRequest = () => {
    if (serverListRequests.get(repository) === request) {
      serverListRequests.delete(repository);
    }
  };
  void request.then(clearRequest, clearRequest);
  return request;
}

/**
 * Estado de navegación y estructura del home: modo (inicio/servidor),
 * servidores del usuario, detalle del servidor activo y sus
 * canales/categorías, y miembros. El chat vive en `useMessagesViewModel`,
 * los DMs en `useDirectMessagesViewModel` y el filtro de amigos en
 * `useFriendsViewModel`.
 */
export function useServerViewModel(
  repository: ServerRepository,
  roleRepository: RoleRepository,
  ownProfile?: UserProfile | null,
) {
  const [mode, setMode] = useState<ViewMode>('home');
  const [fallbackServers, setFallbackServers] = useState<ServerSummary[]>([]);
  const serverDirectory = useMemo(
    () => repository.serverDirectory?.(),
    [repository],
  );
  const servers = serverDirectory
    ? (serverDirectory.window.store.value.value?.items ?? [])
    : fallbackServers;
  const [activeServerId, setActiveServerId] = useState<string | null>(null);
  const [fallbackDetail, setFallbackDetail] = useState<ServerDetail | null>(
    null,
  );
  const directory = useMemo(
    () =>
      activeServerId
        ? (repository.channelDirectory?.(activeServerId) ?? null)
        : null,
    [activeServerId, repository],
  );
  const serverDetail = directory ? directory.detail.value : fallbackDetail;
  const setServerDetail = useCallback(
    (detail: ServerDetail | null) => {
      if (directory && detail) directory.update(detail);
      else setFallbackDetail(detail);
    },
    [directory],
  );
  const [fallbackChannelId, setFallbackChannelId] = useState<string | null>(
    null,
  );
  const activeChannelId = directory
    ? (directory.selected.value?.id ?? null)
    : fallbackChannelId;
  const setActiveChannelId = useCallback(
    (id: string | null) => {
      if (directory && id) directory.select(id);
      else setFallbackChannelId(id);
    },
    [directory],
  );
  const [error, setError] = useState<string | null>(null);
  const [roles, setRoles] = useState<Role[]>([]);
  const serverDetailRequestId = useRef(0);
  // Último layout optimista aplicado por un movimiento. Sirve para saber, al
  // fallar el back, si ese movimiento sigue siendo el actual o si otro ya lo
  // reemplazó (y no corresponde revertirlo).
  const optimisticLayoutRef = useRef<ServerDetail | null>(null);
  const pendingChannelIdRef = useRef<string | null>(null);

  // Después de abandonar un servidor (o de que el backoffice lo elimine) se lo
  // saca de la barra sin volver a pedir la lista; si era el activo se vuelve al
  // inicio, porque ya no hay acceso a sus canales.
  const removeServer = useCallback(
    (serverId: string) => {
      serverDirectory?.exclude(serverId);
      setFallbackServers(current =>
        current.filter(server => server.id !== serverId),
      );
      if (serverId !== activeServerId) return;
      serverDetailRequestId.current += 1;
      setMode('home');
      setActiveServerId(null);
      setServerDetail(null);
      setActiveChannelId(null);
      setRoles([]);
    },
    [activeServerId, setActiveChannelId, setServerDetail, serverDirectory],
  );

  const onMembersError = useCallback(
    (error: unknown) => {
      if (error instanceof ServerNotFoundError && activeServerId)
        removeServer(activeServerId);
      else setError('No se pudieron cargar los miembros');
    },
    [activeServerId, removeServer],
  );
  const {
    members,
    currentMember,
    memberWindow,
    loadingMemberWindow,
    loadMemberWindow,
  } = useServerMembers(
    repository,
    mode === 'server' ? activeServerId : null,
    ownProfile,
    onMembersError,
  );

  const refreshServerDetail = useCallback(async () => {
    if (!activeServerId || mode !== 'server') return;
    const requestId = ++serverDetailRequestId.current;

    try {
      if (directory) {
        await directory.refresh();
      } else {
        const detail = await repository.getServerDetail(activeServerId);
        if (requestId === serverDetailRequestId.current)
          setServerDetail(detail);
      }
    } catch (error) {
      if (requestId !== serverDetailRequestId.current) return;
      if (error instanceof ServerNotFoundError) {
        removeServer(activeServerId);
        return;
      }
      setError('No se pudo cargar el servidor');
    }
  }, [
    activeServerId,
    mode,
    removeServer,
    repository,
    directory,
    setServerDetail,
  ]);

  useEffect(() => {
    let cancelled = false;

    (async () => {
      try {
        if (serverDirectory) {
          await serverDirectory.refresh();
        } else {
          const list = await listServersOnce(repository);
          if (!cancelled) setFallbackServers(list);
        }
      } catch {
        if (!cancelled) setError('No se pudieron cargar los servidores');
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [repository, serverDirectory]);

  useEffect(
    () =>
      serverDirectory?.confirmedIds.subscribe(confirmed => {
        if (activeServerId && confirmed && !confirmed.has(activeServerId))
          removeServer(activeServerId);
      }),
    [activeServerId, removeServer, serverDirectory],
  );

  useEffect(() => {
    if (!activeServerId || mode !== 'server') return;
    let cancelled = false;
    const requestId = ++serverDetailRequestId.current;

    (async () => {
      try {
        if (directory) {
          setFallbackDetail(null);
          await directory.refresh();
        } else {
          const detail = await repository.getServerDetail(activeServerId);
          if (cancelled || requestId !== serverDetailRequestId.current) return;
          setServerDetail(detail);
          const pending = pendingChannelIdRef.current;
          pendingChannelIdRef.current = null;
          const channels = detail.categories.flatMap(
            category => category.channels,
          );
          setActiveChannelId(
            channels.find(channel => channel.id === pending)?.id ??
              firstChannel(detail)?.id ??
              null,
          );
        }
      } catch (error) {
        if (cancelled || requestId !== serverDetailRequestId.current) return;
        if (error instanceof ServerNotFoundError) {
          removeServer(activeServerId);
          return;
        }
        setError('No se pudo cargar el servidor');
      }
    })();

    return () => {
      cancelled = true;
      if (requestId === serverDetailRequestId.current) {
        serverDetailRequestId.current += 1;
      }
    };
  }, [
    activeServerId,
    mode,
    removeServer,
    repository,
    directory,
    setActiveChannelId,
    setServerDetail,
  ]);

  // Los roles llegan aparte de los miembros: la lista de miembros los necesita
  // para ordenar y pintar las bandas. Si el pedido falla se sigue agrupando solo
  // por disponibilidad en lugar de dejar el panel sin miembros.
  useEffect(() => {
    if (!activeServerId || mode !== 'server') return;
    let cancelled = false;

    roleRepository
      .listRoles(activeServerId)
      .then(list => {
        if (!cancelled) setRoles(list);
      })
      .catch(() => {
        if (!cancelled) setRoles([]);
      });

    return () => {
      cancelled = true;
    };
  }, [activeServerId, mode, roleRepository]);

  const selectServer = useCallback(
    (serverId: string) => {
      serverDetailRequestId.current += 1;
      setMode('server');
      if (serverId !== activeServerId) {
        setRoles([]);
        setServerDetail(null);
        setActiveChannelId(null);
        setActiveServerId(serverId);
      } else if (mode === 'server') {
        void refreshServerDetail();
      }
    },
    [
      activeServerId,
      mode,
      refreshServerDetail,
      setActiveChannelId,
      setServerDetail,
    ],
  );

  /**
   * Abre un canal de cualquier servidor (p. ej. volver a la sala de voz desde otro
   * servidor). Con directorio la selección se guarda en el del servidor destino
   * antes de cambiar; sin él, el canal queda pendiente hasta que llega el detalle.
   */
  const selectServerChannel = useCallback(
    (serverId: string, channelId: string) => {
      const target = repository.channelDirectory?.(serverId);
      if (target) target.select(channelId);
      // Volver a `server` recarga el detalle aunque sea el mismo servidor.
      else pendingChannelIdRef.current = channelId;
      if (serverId === activeServerId) {
        if (mode === 'server') pendingChannelIdRef.current = null;
        setMode('server');
        setActiveChannelId(channelId);
        return;
      }
      selectServer(serverId);
    },
    [activeServerId, mode, repository, selectServer, setActiveChannelId],
  );

  const selectHome = useCallback(() => {
    serverDetailRequestId.current += 1;
    setMode('home');
  }, []);

  const deleteCategory = useCallback(
    async (categoryId: string) => {
      try {
        await repository.deleteCategory(categoryId);
      } catch (error) {
        setError(
          error instanceof ServerAccessDeniedError
            ? 'No tienes permisos para eliminar la categoría'
            : 'No se pudo eliminar la categoría',
        );
        return false;
      }

      if (directory) {
        await refreshServerDetail();
        return true;
      }
      if (serverDetail) {
        const categories = serverDetail.categories.filter(
          category => category.id !== categoryId,
        );
        setServerDetail({...serverDetail, categories});
      }

      return true;
    },
    [repository, serverDetail, directory, refreshServerDetail, setServerDetail],
  );

  const updateCategory = useCallback(
    async (categoryId: string, input: {name?: string}) => {
      let updated: {id: string; name: string};
      try {
        updated = await repository.updateCategory(categoryId, input);
      } catch (error) {
        setError(
          error instanceof ServerAccessDeniedError
            ? 'No tienes permisos para editar la categoría'
            : 'No se pudo guardar la categoría',
        );
        return false;
      }

      if (directory) {
        await refreshServerDetail();
        return true;
      }
      if (serverDetail) {
        const categories = serverDetail.categories.map(category =>
          category.id === categoryId
            ? {...category, title: updated.name}
            : category,
        );
        setServerDetail({...serverDetail, categories});
      }

      return true;
    },
    [repository, serverDetail, directory, refreshServerDetail, setServerDetail],
  );

  const selectChannel = useCallback(
    (channelId: string) => {
      setActiveChannelId(channelId);
    },
    [setActiveChannelId],
  );

  const moveChannel = useCallback(
    async (
      channelId: string,
      targetCategoryId: string,
      targetIndex?: number,
    ) => {
      if (!serverDetail) return;
      let base = serverDetail;
      if (directory) {
        try {
          base = await repository.getServerDetail(serverDetail.id);
        } catch {
          setError('No se pudo cargar el servidor');
          return;
        }
      }
      const categories = moveChannelToCategory(
        base.categories,
        channelId,
        targetCategoryId,
        targetIndex,
      );
      if (categories === base.categories) return;

      const moved = categories
        .flatMap(category => category.channels)
        .find(channel => channel.id === channelId);
      const categoryId =
        targetCategoryId === DEFAULT_CHANNEL_CATEGORY_ID
          ? null
          : targetCategoryId;

      // Optimista: el layout se aplica antes de persistir. El back confirma, y
      // si falla se revierte solo cuando este layout sigue siendo el actual.
      const optimisticDetail = {...base, categories};
      optimisticLayoutRef.current = optimisticDetail;
      setServerDetail(optimisticDetail);

      try {
        await repository.moveChannelToCategory(
          channelId,
          categoryId,
          moved?.index ?? 0,
        );
        if (optimisticLayoutRef.current === optimisticDetail)
          optimisticLayoutRef.current = null;
      } catch (error) {
        setError(
          error instanceof ServerAccessDeniedError
            ? 'No tienes permisos para mover el canal'
            : 'No se pudo mover el canal',
        );
        if (optimisticLayoutRef.current === optimisticDetail) {
          optimisticLayoutRef.current = null;
          setServerDetail(base);
        } else {
          // Otro movimiento ya aplicó su layout: no se lo pisa, se reconcilia
          // con el servidor.
          void refreshServerDetail();
        }
        return;
      }
    },
    [refreshServerDetail, repository, serverDetail, directory, setServerDetail],
  );

  const moveCategoryIntoPosition = useCallback(
    async (
      sourceCategoryId: string,
      targetCategoryId: string,
      position: CategoryDropPosition,
    ) => {
      if (!serverDetail) return;
      let base = serverDetail;
      if (directory) {
        try {
          base = await repository.getServerDetail(serverDetail.id);
        } catch {
          setError('No se pudo cargar el servidor');
          return;
        }
      }
      const categories = moveCategory(
        base.categories,
        sourceCategoryId,
        targetCategoryId,
        position,
      );
      if (categories === base.categories) return;

      const realCategories = categories.filter(
        category => category.id !== DEFAULT_CHANNEL_CATEGORY_ID,
      );
      const targetIndex = realCategories.findIndex(
        category => category.id === sourceCategoryId,
      );

      const optimisticDetail = {...base, categories};
      optimisticLayoutRef.current = optimisticDetail;
      setServerDetail(optimisticDetail);

      try {
        await repository.reorderCategory(sourceCategoryId, targetIndex);
        if (optimisticLayoutRef.current === optimisticDetail)
          optimisticLayoutRef.current = null;
      } catch (error) {
        setError(
          error instanceof ServerAccessDeniedError
            ? 'No tienes permisos para reordenar la categoría'
            : 'No se pudo reordenar la categoría',
        );
        if (optimisticLayoutRef.current === optimisticDetail) {
          optimisticLayoutRef.current = null;
          setServerDetail(base);
        } else {
          // Otro movimiento ya aplicó su layout: no se lo pisa, se reconcilia
          // con el servidor.
          void refreshServerDetail();
        }
        return;
      }
    },
    [refreshServerDetail, repository, serverDetail, directory, setServerDetail],
  );

  const clearError = useCallback(() => {
    setError(null);
  }, []);

  const activeChannel = directory
    ? directory.selected.value
    : findChannel(serverDetail, activeChannelId);
  const memberGroups = useMemo(
    () => groupMembersByRole(members, roles),
    [members, roles],
  );

  return {
    mode,
    servers,
    serverWindow: serverDirectory?.window.store.value.value ?? null,
    loadingServerWindow: serverDirectory?.waiting.value ?? false,
    loadServerWindow: serverDirectory
      ? (direction: 'forward' | 'backward') =>
          serverDirectory
            .move(direction)
            .catch(() => setError('No se pudieron cargar los servidores'))
      : undefined,
    activeServerId,
    serverDetail,
    activeChannelId,
    activeChannel,
    error,
    clearError,
    memberGroups,
    currentMember,
    memberWindow,
    loadingMemberWindow,
    loadMemberWindow,
    roles,
    channelWindow: directory?.window.store.value.value ?? null,
    loadingChannels:
      directory?.waiting.value ?? (mode === 'server' && !serverDetail),
    loadChannelWindow: directory
      ? (direction: 'forward' | 'backward') =>
          directory
            .move(direction)
            .catch(() => setError('No se pudieron cargar los canales'))
      : undefined,
    refreshServerDetail,
    selectServer,
    selectServerChannel,
    selectHome,
    removeServer,
    selectChannel,
    moveChannel,
    moveCategory: moveCategoryIntoPosition,
    deleteCategory,
    updateCategory,
  };
}
