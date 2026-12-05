import {useCallback, useEffect, useMemo, useState} from 'react';

import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {Role} from '../../roles/model/RoleModel';
import type {ChannelRepository} from '../model/ChannelRepository';
import {findChannel, highestRolePosition} from '../model/ServerModel';
import type {ServerDetail, ServerMember} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

type ChannelSettingsDependencies = {
  channelId: string;
  serverId: string;
  channelRepository: ChannelRepository;
  serverRepository: ServerRepository;
  roleRepository: RoleRepository;
  onDeleted: () => void;
  /** Username de la sesión actual: define hasta qué rol de la jerarquía llega. */
  currentUsername?: string | null;
};

/** Coordina la carga y las mutaciones de la pantalla de ajustes del canal. */
export function useChannelSettingsViewModel({
  channelId,
  serverId,
  channelRepository,
  serverRepository,
  roleRepository,
  onDeleted,
  currentUsername,
}: ChannelSettingsDependencies) {
  const [serverDetail, setServerDetail] = useState<ServerDetail | null>(null);
  const [roles, setRoles] = useState<Role[]>([]);
  const [members, setMembers] = useState<ServerMember[]>([]);
  const [loadedServerId, setLoadedServerId] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadToken, setReloadToken] = useState(0);
  const isLoading = loadedServerId !== serverId;

  useEffect(() => {
    let cancelled = false;

    void Promise.all([
      serverRepository.getServerDetail(serverId),
      roleRepository.listRoles(serverId).catch(() => []),
      // La fila propia es la que dice qué roles tiene asignados: sin ella no se puede
      // calcular hasta dónde llega en la jerarquía y se tendría que mostrar todo.
      serverRepository.listServerMembers(serverId).catch(() => []),
    ])
      .then(([detail, loadedRoles, loadedMembers]) => {
        if (cancelled) return;
        setServerDetail(detail);
        setRoles(loadedRoles);
        setMembers(loadedMembers);
        setLoadFailed(false);
      })
      .catch(() => {
        if (cancelled) return;
        setServerDetail(null);
        setLoadFailed(true);
      })
      .finally(() => {
        if (!cancelled) setLoadedServerId(serverId);
      });

    return () => {
      cancelled = true;
    };
  }, [roleRepository, serverId, serverRepository, reloadToken]);

  const reload = useCallback(() => {
    setLoadedServerId(null);
    setLoadFailed(false);
    setReloadToken(token => token + 1);
  }, []);

  const channel = useMemo(
    () => findChannel(serverDetail, channelId),
    [channelId, serverDetail],
  );

  const isOwner =
    Boolean(currentUsername) && serverDetail?.ownerUsername === currentUsername;

  /**
   * Roles que el usuario puede administrar en este canal. El backend responde 403 cuando el rol
   * queda por encima de la posición más alta del actor (`ensureCanReorderRole`), así que la lista
   * se recorta acá: ofrecer un rol que va a fallar solo tapa el motivo con un 403. El propietario
   * está por encima de cualquier rol y no se le restringe.
   *
   * Si no se pudo cargar la fila propia, `highestRolePosition` da 0 y la lista queda con el rol
   * base, que es el único rol que todos pueden tocar: preferible a ofrecer de más.
   */
  const administrableRoles = useMemo(() => {
    if (isOwner) {
      return roles;
    }
    const currentMember = members.find(
      member => member.username === currentUsername,
    );
    const highest = highestRolePosition(currentMember, roles);
    return roles.filter(role => role.position <= highest);
  }, [currentUsername, isOwner, members, roles]);

  const saveChannel = useCallback(
    async (id: string, name: string, topic: string) => {
      setIsSaving(true);
      try {
        const updated = await channelRepository.updateChannel(id, {
          name,
          topic,
        });
        setServerDetail(current =>
          current
            ? {
                ...current,
                categories: current.categories.map(category => ({
                  ...category,
                  channels: category.channels.map(candidate =>
                    candidate.id === updated.id ? updated : candidate,
                  ),
                })),
              }
            : current,
        );
      } finally {
        setIsSaving(false);
      }
    },
    [channelRepository],
  );

  const deleteChannel = useCallback(async () => {
    setIsDeleting(true);
    try {
      await channelRepository.deleteChannel(channelId);
      onDeleted();
    } finally {
      setIsDeleting(false);
    }
  }, [channelId, channelRepository, onDeleted]);

  const overrideRolePermissions = useCallback(
    async (id: string, roleId: number, permissions: string[]) => {
      setIsSaving(true);
      try {
        await channelRepository.overrideChannelRolePermissions(
          id,
          roleId,
          permissions,
        );
        // La sobrescritura es solo de este canal, así que no se refleja en los
        // permisos del rol en el servidor: `roles` se queda con los que vino de
        // `GET /servers/{id}/roles`. Los switches quedan con lo guardado, que
        // es el nuevo estado vigente en el canal.
      } finally {
        setIsSaving(false);
      }
    },
    [channelRepository],
  );

  const getRolePermissions = useCallback(
    async (id: string, roleId: number) =>
      channelRepository.getChannelRolePermissions(id, roleId),
    [channelRepository],
  );

  return {
    channel,
    roles: administrableRoles,
    /**
     * Permisos efectivos del usuario sobre el servidor (`myPermissions` del detalle): con ellos
     * la pantalla oculta las pestañas que el backend no le va a permitir usar.
     */
    myPermissions: serverDetail?.myPermissions ?? [],
    isLoading,
    loadFailed,
    reload,
    isSaving,
    isDeleting,
    saveChannel,
    deleteChannel,
    getRolePermissions,
    overrideRolePermissions,
  };
}
