import {useCallback, useEffect, useState} from 'react';

import {transferErrorMessage} from '../model/OwnershipTransferErrors';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';

export type TransferCandidate = {username: string; name: string};

const GENERIC_ERROR =
  'No se pudo iniciar la transferencia. Intentá nuevamente.';

/**
 * Lado del propietario: muestra si el servidor tiene una transferencia
 * pendiente y permite iniciar una nueva tras confirmar el destinatario. Con
 * `repository` nulo (el usuario no es el dueño) queda inactivo.
 */
export function useOwnershipTransferViewModel(
  repository: OwnershipTransferRepository | null,
  serverId: string,
) {
  const [pendingTransfer, setPendingTransfer] =
    useState<OwnershipTransfer | null>(null);
  const [candidate, setCandidate] = useState<TransferCandidate | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!repository) return;

    let cancelled = false;
    repository
      .getPendingTransfer(serverId)
      .then(transfer => {
        if (!cancelled) setPendingTransfer(transfer);
      })
      .catch(() => {
        // Sin el estado pendiente el menú sigue ofreciendo transferir; si ya hay
        // una, el backend responde 409 y se muestra ese error.
      });

    return () => {
      cancelled = true;
    };
  }, [repository, serverId]);

  const startTransfer = useCallback((target: TransferCandidate) => {
    setError(null);
    setCandidate(target);
  }, []);

  const cancelTransfer = useCallback(() => {
    if (!isSubmitting) setCandidate(null);
  }, [isSubmitting]);

  const confirmTransfer =
    useCallback(async (): Promise<OwnershipTransfer | null> => {
      if (!repository || !candidate) return null;

      setIsSubmitting(true);
      setError(null);
      try {
        const transfer = await repository.requestTransfer(
          serverId,
          candidate.username,
        );
        setPendingTransfer(transfer);
        setCandidate(null);
        return transfer;
      } catch (caught) {
        setError(transferErrorMessage(caught, GENERIC_ERROR));
        return null;
      } finally {
        setIsSubmitting(false);
      }
    }, [candidate, repository, serverId]);

  return {
    canTransfer: repository !== null,
    pendingTransfer: repository ? pendingTransfer : null,
    candidate,
    isSubmitting,
    error,
    clearError: useCallback(() => setError(null), []),
    startTransfer,
    cancelTransfer,
    confirmTransfer,
  };
}
