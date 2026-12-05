import {useCallback, useEffect, useState} from 'react';
import {AppState} from 'react-native';

import {
  TransferAlreadyRespondedError,
  transferErrorMessage,
} from '../model/OwnershipTransferErrors';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';

const GENERIC_ERROR =
  'No se pudo responder la transferencia. Intentá nuevamente.';

type Options = {
  onAccepted?: (transfer: OwnershipTransfer) => void;
  onRejected?: (transfer: OwnershipTransfer) => void;
};

/**
 * Lado del destinatario: transferencias que le ofrecieron y todavía no
 * respondió. Se muestran de a una (`current`).
 *
 * No hay notificaciones en tiempo real, así que se consultan al montar y cada
 * vez que la app vuelve al primer plano (en web, cuando la pestaña vuelve a
 * estar visible).
 * TODO: suscribirse al canal en tiempo real cuando exista mensajería, en lugar
 * de consultar en estos dos momentos.
 */
export function useReceivedOwnershipTransfersViewModel(
  repository: OwnershipTransferRepository | null,
  {onAccepted, onRejected}: Options = {},
) {
  const [transfers, setTransfers] = useState<OwnershipTransfer[]>([]);
  // "Decidir después" oculta la solicitud hasta la próxima consulta.
  const [postponedIds, setPostponedIds] = useState<string[]>([]);
  const [isResponding, setIsResponding] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!repository) return;

    let cancelled = false;
    const load = () => {
      repository
        .listReceivedTransfers()
        .then(received => {
          if (cancelled) return;
          setTransfers(received);
          setPostponedIds([]);
        })
        .catch(() => {
          // Una consulta fallida no interrumpe al usuario: se reintenta la
          // próxima vez que la app vuelva al primer plano.
        });
    };

    load();
    const subscription = AppState.addEventListener('change', state => {
      if (state === 'active') load();
    });
    return () => {
      cancelled = true;
      subscription.remove();
    };
  }, [repository]);

  const current =
    transfers.find(transfer => !postponedIds.includes(transfer.id)) ?? null;

  const respond = useCallback(
    async (
      action: (id: string) => Promise<OwnershipTransfer>,
      onDone?: (transfer: OwnershipTransfer) => void,
    ) => {
      if (!current) return;

      setIsResponding(true);
      setError(null);
      try {
        const responded = await action(current.id);
        setTransfers(previous =>
          previous.filter(transfer => transfer.id !== current.id),
        );
        onDone?.(responded);
      } catch (caught) {
        if (caught instanceof TransferAlreadyRespondedError) {
          setTransfers(previous =>
            previous.filter(transfer => transfer.id !== current.id),
          );
        }
        setError(transferErrorMessage(caught, GENERIC_ERROR));
      } finally {
        setIsResponding(false);
      }
    },
    [current],
  );

  const accept = useCallback(() => {
    if (!repository) return Promise.resolve();
    return respond(id => repository.acceptTransfer(id), onAccepted);
  }, [onAccepted, repository, respond]);

  const reject = useCallback(() => {
    if (!repository) return Promise.resolve();
    return respond(id => repository.rejectTransfer(id), onRejected);
  }, [onRejected, repository, respond]);

  const postpone = useCallback(() => {
    if (current && !isResponding) {
      setPostponedIds(previous => [...previous, current.id]);
    }
  }, [current, isResponding]);

  return {
    current,
    isResponding,
    error,
    clearError: useCallback(() => setError(null), []),
    accept,
    reject,
    postpone,
  };
}
