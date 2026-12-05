import {ApiError} from '@discordia/api-client';
import {useCallback, useRef, useState} from 'react';

import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {initialsFor} from '../../../shared/format/userIdentity';
import type {DirectMessageConversation} from '../../server/model/ServerModel';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';

const DRAFT_PREFIX = 'draft:';
/** Mismos límites que valida messaging-service al enviar un DM. */
const USERNAME_MIN_LENGTH = 3;
const USERNAME_MAX_LENGTH = 22;

function normalizeUsername(value: string): string {
  return value.trim().replace(/^@+/, '').toLowerCase();
}

function validateUsername(value: string): string | null {
  if (!value) {
    return 'Escribí un nombre de usuario';
  }
  if (value.length < USERNAME_MIN_LENGTH) {
    return `El nombre de usuario debe tener al menos ${USERNAME_MIN_LENGTH} caracteres`;
  }
  if (value.length > USERNAME_MAX_LENGTH) {
    return `El nombre de usuario no puede superar los ${USERNAME_MAX_LENGTH} caracteres`;
  }
  return null;
}

function draftFromProfile(
  summary: CachedPublicProfile,
): DirectMessageConversation {
  const username = summary.username.toLowerCase();
  const name = summary.alias.trim() || username;
  return {
    id: `${DRAFT_PREFIX}${username}`,
    name,
    initials: initialsFor(name),
    color: summary.fallbackColor,
    state: summary.state,
    photo: summary.thumbnailUri,
    avatarCrop: summary.avatarCrop,
    username,
    description: summary.description,
    createdAt: summary.createdAt,
    statusText: summary.statusText,
  };
}

/**
 * Resuelve el username de un DM a una conversación abrible. Si el usuario ya
 * tiene conversación devuelve esa; si no, valida el perfil público y arma un
 * borrador local. El servidor no crea nada hasta que se envía el primer mensaje.
 */
export function useStartDirectMessage({
  publicProfiles,
  currentUsername,
  conversations,
}: {
  publicProfiles: PublicProfileRepository | null;
  currentUsername: string | null;
  conversations: DirectMessageConversation[];
}) {
  const [isStarting, setIsStarting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const startingRef = useRef(false);

  const clearError = useCallback(() => setError(null), []);

  const start = useCallback(
    async (rawUsername: string): Promise<DirectMessageConversation | null> => {
      if (startingRef.current) return null;

      const username = normalizeUsername(rawUsername);
      const validationError = validateUsername(username);
      if (validationError) {
        setError(validationError);
        return null;
      }

      if (username === (currentUsername?.trim().toLowerCase() ?? '')) {
        setError('No podés iniciarte un mensaje directo');
        return null;
      }

      const existing = conversations.find(
        conversation =>
          conversation.username?.trim().toLowerCase() === username,
      );
      if (existing) {
        setError(null);
        return existing;
      }

      if (!publicProfiles) {
        setError('No se pudo verificar el usuario');
        return null;
      }

      startingRef.current = true;
      setIsStarting(true);
      setError(null);
      try {
        const summary = await publicProfiles.getProfileSummary(username);
        return draftFromProfile(summary);
      } catch (lookupError) {
        setError(
          lookupError instanceof ApiError && lookupError.status === 404
            ? 'No existe un usuario con ese nombre'
            : 'No se pudo verificar el usuario',
        );
        return null;
      } finally {
        startingRef.current = false;
        setIsStarting(false);
      }
    },
    [conversations, currentUsername, publicProfiles],
  );

  return {start, isStarting, error, clearError};
}
