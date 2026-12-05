import {useCallback, useEffect, useState} from 'react';

import type {ServerEmojiCatalog} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';

/**
 * Catálogo de emojis de un servidor. Lo usan el chat (selector y render de mensajes) y la
 * solapa de ajustes. Si falla la carga el chat sigue: los tokens se muestran como `:nombre:`.
 *
 * Las URLs de las imágenes vencen, así que con `refreshMs` el catálogo se vuelve a pedir
 * periódicamente mientras la pantalla está abierta.
 */
export function useServerEmojiCatalog(
  repository: ServerEmojiRepository | null,
  serverId: string | null,
  refreshMs?: number,
) {
  const [catalog, setCatalog] = useState<ServerEmojiCatalog | null>(null);
  const [isLoading, setIsLoading] = useState(
    repository !== null && serverId !== null,
  );
  const [error, setError] = useState<string | null>(null);
  const [loadedFor, setLoadedFor] = useState<string | null>(null);

  // Al cambiar de servidor se descarta el catálogo anterior en el render, no en un effect.
  if (loadedFor !== serverId) {
    setLoadedFor(serverId);
    setCatalog(null);
    setError(null);
    setIsLoading(repository !== null && serverId !== null);
  }

  const reload = useCallback(async (): Promise<ServerEmojiCatalog | null> => {
    if (!repository || !serverId) return null;
    try {
      const next = await repository.listEmojis(serverId);
      setCatalog(next);
      setError(null);
      return next;
    } catch {
      setError('No se pudieron cargar los emojis del servidor.');
      return null;
    } finally {
      setIsLoading(false);
    }
  }, [repository, serverId]);

  useEffect(() => {
    let cancelled = false;
    if (!repository || !serverId) return;
    const load = () =>
      repository.listEmojis(serverId).then(
        next => {
          if (cancelled) return;
          setCatalog(next);
          setError(null);
          setIsLoading(false);
        },
        () => {
          if (cancelled) return;
          setError('No se pudieron cargar los emojis del servidor.');
          setIsLoading(false);
        },
      );
    void load();
    const timer = refreshMs ? setInterval(() => void load(), refreshMs) : null;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [repository, serverId, refreshMs]);

  return {catalog, setCatalog, isLoading, error, reload};
}
