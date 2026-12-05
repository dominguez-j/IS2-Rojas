import {useCallback, useState} from 'react';

import {LeaveServerError} from '../model/ServerErrors';
import type {ServerSummary} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

/**
 * `confirm`: se pide confirmar la salida. `ownerBlocked`: quien quiere salir es
 * el propietario y antes tiene que transferir la propiedad o eliminar el
 * servidor (CA 2), así que el modal no ofrece salir.
 */
export type LeaveServerStep = 'confirm' | 'ownerBlocked';

type LeaveServerViewModelInput = {
  repository: ServerRepository;
  currentUsername: string | null;
  /** El usuario salió: quien lo usa saca el servidor de la barra. */
  onLeft: (serverId: string) => void;
};

/**
 * Flujo de "Abandonar servidor". El caso del propietario se resuelve sin pegarle
 * al backend porque `ownerUsername` ya viene en el servidor; si igual llega el
 * 409 (por ejemplo, porque se le transfirió la propiedad mientras tanto) el modal
 * pasa al mismo paso `ownerBlocked`.
 */
export function useLeaveServerViewModel({
  repository,
  currentUsername,
  onLeft,
}: LeaveServerViewModelInput) {
  const [server, setServer] = useState<ServerSummary | null>(null);
  const [step, setStep] = useState<LeaveServerStep>('confirm');
  const [isLeaving, setIsLeaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const open = useCallback(
    (target: ServerSummary) => {
      setError(null);
      setServer(target);
      setStep(
        currentUsername !== null && target.ownerUsername === currentUsername
          ? 'ownerBlocked'
          : 'confirm',
      );
    },
    [currentUsername],
  );

  const close = useCallback(() => {
    if (isLeaving) return;
    setServer(null);
    setError(null);
  }, [isLeaving]);

  const confirm = useCallback(async () => {
    if (!server || step !== 'confirm' || isLeaving) return;

    setIsLeaving(true);
    setError(null);
    try {
      await repository.leaveServer(server.id);
      setServer(null);
      onLeft(server.id);
    } catch (caught) {
      if (caught instanceof LeaveServerError && caught.reason === 'owner') {
        setStep('ownerBlocked');
      } else if (caught instanceof LeaveServerError) {
        // Ya no era miembro: el resultado es el mismo que haber salido.
        setServer(null);
        onLeft(server.id);
      } else {
        setError('No se pudo abandonar el servidor. Intentá de nuevo.');
      }
    } finally {
      setIsLeaving(false);
    }
  }, [isLeaving, onLeft, repository, server, step]);

  return {server, step, isLeaving, error, open, close, confirm};
}
