import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';

import {ConfirmBlockModal} from '../../features/blocks/view/ConfirmBlockModal';
import type {
  BlockedUser,
  BlockRepository,
} from '../../features/blocks/model/BlockRepository';

type BlocksContextValue = {
  users: BlockedUser[];
  loading: boolean;
  error: string | null;
  isBlocked: (username?: string | null) => boolean;
  block: (username: string) => Promise<void>;
  unblock: (username: string) => Promise<void>;
  /** Abre la confirmación global desde cualquier perfil. */
  requestBlock: (username: string, name: string) => void;
  refresh: () => Promise<void>;
};

const Context = createContext<BlocksContextValue | null>(null);

const normalize = (username: string) => username.trim().toLowerCase();

/**
 * Estado compartido de los bloqueos iniciados por el usuario autenticado.
 * La política del backend es bidireccional; esta lista solo contiene los
 * bloqueos que el usuario creó, no los que otros crearon contra él.
 */
export function BlocksProvider({
  repository,
  children,
}: {
  repository: BlockRepository | null;
  children: ReactNode;
}) {
  const [users, setUsers] = useState<BlockedUser[]>([]);
  const [loading, setLoading] = useState(Boolean(repository));
  const [error, setError] = useState<string | null>(null);
  const [pendingBlock, setPendingBlock] = useState<{
    username: string;
    name: string;
  } | null>(null);
  const [confirmingBlock, setConfirmingBlock] = useState(false);
  const [confirmBlockError, setConfirmBlockError] = useState<string | null>(
    null,
  );

  const refresh = useCallback(async () => {
    if (!repository) {
      setUsers([]);
      setError(null);
      return;
    }
    setLoading(true);
    try {
      setUsers(await repository.list());
      setError(null);
    } catch {
      setError('No pudimos cargar tus usuarios bloqueados.');
    } finally {
      setLoading(false);
    }
  }, [repository]);

  useEffect(() => {
    if (!repository) return;
    let cancelled = false;
    repository
      .list()
      .then(list => {
        if (cancelled) return;
        setUsers(list);
        setError(null);
      })
      .catch(() => {
        if (!cancelled) setError('No pudimos cargar tus usuarios bloqueados.');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [repository]);

  const blocked = useMemo(
    () => new Set(users.map(user => normalize(user.username))),
    [users],
  );

  const block = useCallback(
    async (username: string) => {
      if (!repository) throw new Error('No hay sesión para bloquear usuarios');
      const normalized = normalize(username);
      await repository.block(normalized);
      setUsers(current =>
        current.some(user => normalize(user.username) === normalized)
          ? current
          : [
              ...current,
              {username: normalized, createdAt: new Date().toISOString()},
            ],
      );
    },
    [repository],
  );

  const unblock = useCallback(
    async (username: string) => {
      if (!repository)
        throw new Error('No hay sesión para desbloquear usuarios');
      const normalized = normalize(username);
      await repository.unblock(normalized);
      setUsers(current =>
        current.filter(user => normalize(user.username) !== normalized),
      );
    },
    [repository],
  );

  const requestBlock = useCallback((username: string, name: string) => {
    setConfirmBlockError(null);
    setPendingBlock({username: normalize(username), name});
  }, []);

  const confirmBlock = useCallback(async () => {
    if (!pendingBlock) return;
    setConfirmingBlock(true);
    setConfirmBlockError(null);
    try {
      await block(pendingBlock.username);
      setPendingBlock(null);
    } catch {
      setConfirmBlockError('No se pudo bloquear. Intentá de nuevo.');
    } finally {
      setConfirmingBlock(false);
    }
  }, [block, pendingBlock]);

  const cancelBlock = useCallback(() => {
    if (confirmingBlock) return;
    setPendingBlock(null);
    setConfirmBlockError(null);
  }, [confirmingBlock]);

  const value = useMemo<BlocksContextValue>(
    () => ({
      users,
      loading,
      error,
      isBlocked: username =>
        Boolean(username) && blocked.has(normalize(username as string)),
      block,
      unblock,
      requestBlock,
      refresh,
    }),
    [block, blocked, error, loading, refresh, requestBlock, unblock, users],
  );

  return (
    <>
      <Context.Provider value={value}>{children}</Context.Provider>
      {/*
        Se monta recién cuando hay una confirmación pendiente. Si el Modal
        existiera desde el arranque, en native queda debajo de otros modales
        abiertos después (como el perfil) y la confirmación no se ve.
      */}
      {pendingBlock ? (
        <ConfirmBlockModal
          visible
          name={pendingBlock.name}
          busy={confirmingBlock}
          error={confirmBlockError}
          onConfirm={() => void confirmBlock()}
          onCancel={cancelBlock}
          onErrorDismiss={() => setConfirmBlockError(null)}
        />
      ) : null}
    </>
  );
}

const EMPTY_BLOCKS: BlocksContextValue = {
  users: [],
  loading: false,
  error: null,
  isBlocked: () => false,
  block: async () => undefined,
  unblock: async () => undefined,
  requestBlock: () => undefined,
  refresh: async () => undefined,
};

/**
 * Las vistas aisladas (tests, stories o modales fuera de la sesión) reciben un
 * contexto vacío; la pantalla autenticada siempre monta el provider real.
 */
export function useBlocks(): BlocksContextValue {
  return useContext(Context) ?? EMPTY_BLOCKS;
}
