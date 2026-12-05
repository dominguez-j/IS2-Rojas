import {useCallback, useEffect, useState, type SetStateAction} from 'react';
import type {UserProfile} from '@discordia/contracts';
import type {ServerRepository} from '../model/ServerRepository';
import type {ServerMember} from '../model/ServerModel';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';

type Snapshot = {
  repository: ServerRepository | null;
  serverId: string | null;
  members: ServerMember[];
  isLoading: boolean;
  error: unknown;
};

function retainVisibleProfiles(
  members: ServerMember[],
  previous: ServerMember[],
): ServerMember[] {
  const byUsername = new Map(
    previous.flatMap(member =>
      member.username ? [[member.username.toLowerCase(), member] as const] : [],
    ),
  );
  return members.map(member => {
    const old = member.username
      ? byUsername.get(member.username.toLowerCase())
      : undefined;
    if (!old) return member;
    if (member.profileStatus === 'loading' && old.profileStatus !== 'loading') {
      return {...old, roles: member.roles, joinedAt: member.joinedAt};
    }
    return {...member, id: old.id};
  });
}

/** Caché primero, respuesta autoritativa después; descarta respuestas de otra navegación o cuenta. */
export function useFallbackServerMembers(
  repository: ServerRepository,
  serverId: string | null,
  ownProfile?: UserProfile | null,
  onError?: (error: unknown) => void,
) {
  const [snapshot, setSnapshot] = useState<Snapshot>({
    repository: null,
    serverId: null,
    members: [],
    isLoading: false,
    error: null,
  });
  const setMembers = useCallback((update: SetStateAction<ServerMember[]>) => {
    setSnapshot(current => ({
      ...current,
      members: typeof update === 'function' ? update(current.members) : update,
    }));
  }, []);

  useEffect(() => {
    let cancelled = false;
    if (!serverId) return;
    const belongsHere = (current: Snapshot) =>
      current.serverId === serverId && current.repository === repository;
    setSnapshot(current => ({
      repository,
      serverId,
      members: belongsHere(current) ? current.members : [],
      isLoading: !belongsHere(current) || current.members.length === 0,
      error: null,
    }));
    void (async () => {
      const cached = await repository
        .getCachedServerMembers?.(serverId, ownProfile)
        .catch(() => null);
      if (cancelled) return;
      if (cached)
        setSnapshot(current => ({
          repository,
          serverId,
          members: retainVisibleProfiles(
            cached,
            belongsHere(current) ? current.members : [],
          ),
          isLoading: false,
          error: null,
        }));
      try {
        const members = await repository.listServerMembers(
          serverId,
          ownProfile,
        );
        if (cancelled) return;
        setSnapshot(current => ({
          repository,
          serverId,
          members: retainVisibleProfiles(
            members,
            belongsHere(current) ? current.members : [],
          ),
          isLoading: false,
          error: null,
        }));
      } catch (error) {
        if (cancelled) return;
        const forbidden =
          error instanceof ServerAccessDeniedError ||
          error instanceof ServerNotFoundError;
        setSnapshot(current => ({
          ...current,
          members: forbidden ? [] : current.members,
          isLoading: false,
          error,
        }));
        onError?.(error);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [repository, serverId, ownProfile, onError]);

  const visible =
    snapshot.serverId === serverId && snapshot.repository === repository;
  return {
    members: visible && serverId ? snapshot.members : [],
    isLoading: Boolean(serverId) && (!visible || snapshot.isLoading),
    error: visible ? snapshot.error : null,
    setMembers,
  };
}
