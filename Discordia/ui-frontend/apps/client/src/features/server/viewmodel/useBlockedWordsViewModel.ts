import {useCallback, useEffect, useRef, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerRepository} from '../model/ServerRepository';

export const BLOCKED_WORD_MAX_LENGTH = 64;

/**
 * Forma canónica de una palabra prohibida: minúsculas y sin espacios en los
 * bordes, solo letras. Devuelve `null` si no es válida. Refleja la validación
 * de server-service (`\p{L}+`, máx. 64).
 */
export function normalizeBlockedWord(raw: string): string | null {
  const word = raw.trim().toLowerCase();
  if (word.length === 0 || word.length > BLOCKED_WORD_MAX_LENGTH) {
    return null;
  }
  if (!/^[\p{L}]+$/u.test(word)) {
    return null;
  }
  return word;
}

type BlockedWordsViewModelInput = {
  serverId: string;
  repository: ServerRepository;
};

/**
 * Edición de la lista de palabras prohibidas. El backend reemplaza la lista
 * completa, así que la pantalla acumula los cambios locales (agregar/quitar) y
 * los confirma con un único guardado; el usuario ve exactamente lo que se va a
 * aplicar a los mensajes a partir de ese momento.
 */
export function useBlockedWordsViewModel({
  serverId,
  repository,
}: BlockedWordsViewModelInput) {
  const [words, setWords] = useState<string[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const load = useCallback(async () => {
    try {
      const list = await repository.getBlockedWords(serverId);
      if (mountedRef.current) {
        setWords(list);
        setDirty(false);
        setError(null);
        setIsLoading(false);
      }
    } catch (caught) {
      if (mountedRef.current) {
        setError(
          caught instanceof MemberModerationError
            ? caught.message
            : 'No se pudieron cargar las palabras prohibidas. Intentá de nuevo.',
        );
        setIsLoading(false);
      }
    }
  }, [repository, serverId]);

  /** Agrega la palabra normalizada; devuelve el motivo si no se puede. */
  const addWord = useCallback(
    (raw: string): string | null => {
      const word = normalizeBlockedWord(raw);
      if (word === null) {
        return 'La palabra solo puede contener letras, sin espacios, hasta 64 caracteres.';
      }
      if (words.includes(word)) {
        return 'Esa palabra ya está en la lista.';
      }
      setWords(current => [...current, word].sort());
      setDirty(true);
      setSuccess(null);
      return null;
    },
    [words],
  );

  const removeWord = useCallback((word: string) => {
    setWords(current => current.filter(item => item !== word));
    setDirty(true);
    setSuccess(null);
  }, []);

  const save = useCallback(
    async (wordsToSave = words) => {
      setIsSaving(true);
      setError(null);
      setSuccess(null);
      try {
        const saved = await repository.updateBlockedWords(
          serverId,
          wordsToSave,
        );
        if (mountedRef.current) {
          setWords(saved);
          setDirty(false);
          setSuccess('Palabras prohibidas actualizadas.');
        }
      } catch (caught) {
        if (mountedRef.current) {
          setError(
            caught instanceof MemberModerationError
              ? caught.message
              : 'No se pudieron guardar los cambios. Intentá de nuevo.',
          );
        }
      } finally {
        if (mountedRef.current) {
          setIsSaving(false);
        }
      }
    },
    [repository, serverId, words],
  );

  return {
    words,
    isLoading,
    isSaving,
    error,
    success,
    dirty,
    addWord,
    removeWord,
    save,
    reload: load,
  };
}
