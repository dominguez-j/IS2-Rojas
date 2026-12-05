import {useThumbnailInterest} from '../../../shared/realtime/RealtimeProvider';
import {useEffect} from 'react';
import {usePublicProfiles} from '../../../shared/profile/ProfileProvider';
import type {ChatMessage} from '../model/ServerModel';

/** Resuelve autores sin depender de que todavía pertenezcan al servidor. */
export function useMessageAuthors<T extends ChatMessage>(
  messages: T[],
  currentUserColor: string,
  active = true,
): T[] {
  const repository = usePublicProfiles();
  const key = [
    ...new Set(
      messages
        .filter(message => !message.isCurrentUser)
        .map(message => message.authorId.toLowerCase())
        .filter(Boolean),
    ),
  ]
    .sort()
    .join('|');

  useThumbnailInterest(active && key ? key.split('|') : []);

  useEffect(() => {
    if (!repository || !active || !key) return;
    void repository.ensureSummaries(key.split('|')).catch(() => undefined);
  }, [repository, active, key]);

  if (!repository || !active) return messages;
  return messages.map(message => {
    if (message.isCurrentUser || !message.authorId) return message;
    const store = repository.summaryFor(message.authorId).store;
    const summary = store.value.value;
    const loading =
      !store.error.value &&
      (!summary || (summary.avatarUploadId !== null && store.isLoading.value));
    const name = summary?.alias || message.authorName;
    return {
      ...message,
      authorName: name,
      authorInitials: summary
        ? name.trim().slice(0, 1).toUpperCase()
        : message.authorInitials,
      authorColor: summary?.fallbackColor ?? currentUserColor,
      authorPhoto: summary?.thumbnailUri ?? null,
      authorCrop: summary?.avatarCrop ?? null,
      authorAvatarLoading: !summary?.thumbnailUri && loading,
    } as T;
  });
}
