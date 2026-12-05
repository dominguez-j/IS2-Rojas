import {useThumbnailInterest} from '../../../shared/realtime/RealtimeProvider';
import {useEffect} from 'react';
import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {
  useCachedOwnProfile,
  usePublicProfiles,
} from '../../../shared/profile/ProfileProvider';
import type {VoiceParticipant} from '../model/VoiceModel';

export function useVoiceParticipantAvatars(participants: VoiceParticipant[]) {
  const repository = usePublicProfiles();
  const ownProfile = useCachedOwnProfile();
  const usernames = [
    ...new Set(
      participants.map(participant => participant.username.toLowerCase()),
    ),
  ]
    .sort()
    .join('|');

  useThumbnailInterest(usernames ? usernames.split('|') : []);

  useEffect(() => {
    if (!repository || !usernames) return;
    void repository
      .ensureSummaries(usernames.split('|'))
      .catch(() => undefined);
  }, [repository, usernames]);

  return [...participants]
    .sort(
      (a, b) =>
        a.username.localeCompare(b.username, undefined, {
          sensitivity: 'base',
        }) || a.username.localeCompare(b.username),
    )
    .map(participant => {
      const summary = repository?.summaryFor(participant.username).store.value
        .value;
      return {
        ...participant,
        // El alias es lo que se muestra en el resto de la app; sin perfil cargado, el username.
        displayName: summary?.alias?.trim() || participant.username,
        avatarUri: summary?.thumbnailUri ?? null,
        avatarCrop: summary?.avatarCrop ?? null,
        avatarColor:
          summary?.fallbackColor ??
          ownProfile?.fallbackColor ??
          DEFAULT_AVATAR_FALLBACK_COLOR,
      };
    });
}
