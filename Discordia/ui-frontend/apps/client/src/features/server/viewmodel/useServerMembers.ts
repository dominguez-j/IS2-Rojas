import {useCallback, useEffect, useMemo, type SetStateAction} from 'react';
import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  type UserProfile,
} from '@discordia/contracts';
import type {ServerRepository} from '../model/ServerRepository';
import type {ServerMember} from '../model/ServerModel';
import {useFallbackServerMembers} from './useFallbackServerMembers';
import {
  useCachedOwnProfile,
  usePublicProfileSummaries,
  usePublicProfileStatuses,
} from '../../../shared/profile/ProfileProvider';
import {applyOwnProfileSummary} from '../../../shared/profile/applyOwnProfileSummary';
import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import type {WindowDirection} from '../../../shared/cache/SlidingWindow';

export function useServerMembers(
  repository: ServerRepository,
  serverId: string | null,
  ownProfile?: UserProfile | null,
  onError?: (error: unknown) => void,
) {
  const directory = useMemo(
    () => (serverId ? repository.memberDirectory?.(serverId) : undefined),
    [repository, serverId],
  );
  const fallback = useFallbackServerMembers(
    repository,
    directory ? null : serverId,
    ownProfile,
    onError,
  );
  const snapshot = directory?.window.store.value.value;
  const usernames = snapshot?.items.map(item => item.username) ?? [];
  const summaries = usePublicProfileSummaries(usernames);
  const statuses = usePublicProfileStatuses(usernames);
  const cachedOwn = useCachedOwnProfile();
  const own = useMemo(
    () =>
      ownProfile
        ? {
            ...ownProfile,
            fallbackColor:
              ownProfile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
            photo: ownProfile.photo || null,
            avatarCrop: ownProfile.avatarCrop ?? null,
          }
        : cachedOwn,
    [ownProfile, cachedOwn],
  );

  const members = useMemo<ServerMember[]>(
    () =>
      snapshot?.items.map(item => {
        const username = item.username.toLowerCase();
        const base: ServerMember = {
          id: item.username,
          username: item.username,
          name: item.username,
          initials: item.username.slice(0, 1).toUpperCase(),
          roles: item.roles,
          joinedAt: item.joinedAt,
          photo: null,
          color: DEFAULT_AVATAR_FALLBACK_COLOR,
          state: 'hidden',
          profileStatus: 'loading',
        };
        const member = applyOwnProfileSummary(
          applyPublicProfileSummary(base, summaries[username]),
          own,
        );
        return member.profileStatus === 'loading' &&
          statuses[username] === 'error'
          ? {...member, profileStatus: 'error'}
          : member;
      }) ?? [],
    [snapshot, summaries, statuses, own],
  );

  useEffect(() => {
    if (!directory) return;
    const release = directory.window.retain();
    void directory.refresh().catch(() => undefined);
    return release;
  }, [directory]);
  const error = directory?.window.store.error.value;
  useEffect(() => {
    if (error) onError?.(error);
  }, [error, onError]);
  const setMembers = useCallback(
    (update: SetStateAction<ServerMember[]>) => {
      if (!directory) {
        fallback.setMembers(update);
        return;
      }
      const next = typeof update === 'function' ? update(members) : update;
      const retained = new Set(
        next.map(member => member.username?.toLowerCase()),
      );
      directory.removeWhere(item => !retained.has(item.username.toLowerCase()));
    },
    [directory, fallback, members],
  );
  const loadMemberWindow = useCallback(
    async (direction: WindowDirection) => {
      await directory?.move(direction).catch(() => undefined);
    },
    [directory],
  );
  const ownMembership = directory?.ownMember.value;
  const currentMember = ownMembership
    ? {
        ...members.find(
          member =>
            member.username?.toLowerCase() ===
            ownMembership.username.toLowerCase(),
        ),
        id: ownMembership.username,
        username: ownMembership.username,
        name: ownMembership.username,
        initials: ownMembership.username.slice(0, 1),
        color: DEFAULT_AVATAR_FALLBACK_COLOR,
        state: 'hidden' as const,
        roles: ownMembership.roles,
      }
    : (members.find(
        member =>
          member.username?.toLowerCase() === own?.username.toLowerCase(),
      ) ?? null);
  return directory
    ? {
        members,
        currentMember,
        setMembers,
        isLoading: !snapshot?.meta && directory.waiting.value,
        error,
        memberWindow: snapshot ?? null,
        loadingMemberWindow: directory.waiting.value,
        loadMemberWindow,
      }
    : {
        ...fallback,
        currentMember:
          fallback.members.find(
            member =>
              member.username?.toLowerCase() === own?.username.toLowerCase(),
          ) ?? null,
        memberWindow: null,
        loadingMemberWindow: fallback.isLoading,
        loadMemberWindow: undefined,
      };
}
