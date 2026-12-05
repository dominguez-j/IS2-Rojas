import {useCallback, useEffect, useRef, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {ModerationAuditEntry} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

type AuditLogViewModelInput = {
  serverId: string;
  repository: ServerRepository;
  /** Entradas por página; si una página trae menos, no hay más para cargar. */
  pageSize?: number;
};

export const AUDIT_LOG_PAGE_SIZE = 50;

const LOAD_ERROR =
  'No se pudo cargar el registro de auditoría. Intentá de nuevo.';

function errorMessage(caught: unknown): string {
  return caught instanceof MemberModerationError ? caught.message : LOAD_ERROR;
}

/**
 * Registro de auditoría de moderación del servidor. Es de solo lectura: carga
 * las acciones de moderación de más reciente a más vieja, de a una página, y
 * permite pedir las anteriores con `loadMore`.
 *
 * El cursor es el `id` de la última entrada. Ese id es un timestamp en
 * nanosegundos y en JS pierde precisión, así que la página siguiente puede
 * repetir la última entrada: se descartan los ids que ya están en la lista.
 */
export function useAuditLogViewModel({
  serverId,
  repository,
  pageSize = AUDIT_LOG_PAGE_SIZE,
}: AuditLogViewModelInput) {
  const [entries, setEntries] = useState<ModerationAuditEntry[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const mountedRef = useRef(true);
  const entriesRef = useRef<ModerationAuditEntry[]>([]);
  const loadingMoreRef = useRef(false);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const load = useCallback(async () => {
    try {
      const list = await repository.listAuditLog(serverId, {limit: pageSize});
      if (mountedRef.current) {
        entriesRef.current = list;
        setEntries(list);
        setHasMore(list.length >= pageSize);
        setError(null);
        setIsLoading(false);
      }
    } catch (caught) {
      if (mountedRef.current) {
        setError(errorMessage(caught));
        setIsLoading(false);
      }
    }
  }, [repository, serverId, pageSize]);

  const loadMore = useCallback(async () => {
    const last = entriesRef.current[entriesRef.current.length - 1];
    if (!last || loadingMoreRef.current) {
      return;
    }
    loadingMoreRef.current = true;
    setIsLoadingMore(true);
    try {
      const page = await repository.listAuditLog(serverId, {
        before: last.id,
        limit: pageSize,
      });
      if (mountedRef.current) {
        const known = new Set(entriesRef.current.map(entry => entry.id));
        const next = [
          ...entriesRef.current,
          ...page.filter(entry => !known.has(entry.id)),
        ];
        entriesRef.current = next;
        setEntries(next);
        setHasMore(page.length >= pageSize);
        setError(null);
      }
    } catch (caught) {
      if (mountedRef.current) {
        setError(errorMessage(caught));
      }
    } finally {
      loadingMoreRef.current = false;
      if (mountedRef.current) {
        setIsLoadingMore(false);
      }
    }
  }, [repository, serverId, pageSize]);

  return {
    entries,
    isLoading,
    isLoadingMore,
    hasMore,
    error,
    reload: load,
    loadMore,
  };
}
