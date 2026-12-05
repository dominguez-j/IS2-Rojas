import {useCallback, useRef, useState} from 'react';

import type {ChatMessage, MessageSearchResult} from '../model/ServerModel';

export const MESSAGE_SEARCH_PAGE_SIZE = 20;

type SearchPage<T extends ChatMessage> = {
  items: T[];
  total: number;
};

type UseMessageSearchViewModelOptions<T extends ChatMessage> = {
  searchMessages: (
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<SearchPage<T>>;
};

type SearchOverrides = {
  query?: string;
  author?: string;
};

/**
 * Estado de la búsqueda de mensajes del servidor activo. La consulta se ejecuta
 * explícitamente (botón o enter) y siempre vuelve a la página 1; los controles
 * de paginación mantienen el texto y el autor vigentes.
 */
export function useMessageSearchViewModel<
  T extends ChatMessage = MessageSearchResult,
>({searchMessages}: UseMessageSearchViewModelOptions<T>) {
  const [query, setQuery] = useState('');
  const [author, setAuthorState] = useState('');
  const [results, setResults] = useState<T[]>([]);
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [hasSearched, setHasSearched] = useState(false);
  const requestId = useRef(0);

  const totalPages = Math.max(1, Math.ceil(total / MESSAGE_SEARCH_PAGE_SIZE));

  const runSearch = useCallback(
    async (targetPage: number, overrides?: SearchOverrides) => {
      const nextQuery = (overrides?.query ?? query).trim();
      const nextAuthor = (overrides?.author ?? author).trim();
      if (!nextQuery && !nextAuthor) {
        setError('Ingresá un texto o elegí un autor para buscar.');
        return;
      }

      const currentRequest = ++requestId.current;
      setLoading(true);
      setError(null);
      try {
        const response = await searchMessages(
          nextQuery,
          nextAuthor || undefined,
          MESSAGE_SEARCH_PAGE_SIZE,
          (targetPage - 1) * MESSAGE_SEARCH_PAGE_SIZE,
        );
        if (currentRequest !== requestId.current) return;
        setResults(response.items);
        setTotal(response.total);
        setPage(targetPage);
        setHasSearched(true);
      } catch {
        if (currentRequest !== requestId.current) return;
        setResults([]);
        setTotal(0);
        setHasSearched(true);
        setError('No se pudieron buscar los mensajes.');
      } finally {
        if (currentRequest === requestId.current) {
          setLoading(false);
        }
      }
    },
    [author, query, searchMessages],
  );

  const search = useCallback(
    (overrides?: SearchOverrides) => runSearch(1, overrides),
    [runSearch],
  );

  const goToPage = useCallback(
    (targetPage: number) => {
      if (
        loading ||
        targetPage < 1 ||
        targetPage > totalPages ||
        targetPage === page
      ) {
        return;
      }
      void runSearch(targetPage);
    },
    [loading, page, runSearch, totalPages],
  );

  const setAuthor = useCallback(
    (value: string) => {
      setAuthorState(value);
      if (hasSearched) {
        void runSearch(1, {author: value});
      }
    },
    [hasSearched, runSearch],
  );

  return {
    query,
    setQuery,
    author,
    setAuthor,
    results,
    page,
    total,
    totalPages,
    loading,
    error,
    hasSearched,
    search,
    goToPage,
  };
}
