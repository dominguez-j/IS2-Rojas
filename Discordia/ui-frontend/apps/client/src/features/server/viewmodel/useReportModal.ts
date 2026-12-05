import {useCallback, useState} from 'react';

import {ReportAlreadyPendingError} from '../model/ServerErrors';
import type {ReportTargetType} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

/** Contenido a reportar: un mensaje o un usuario del servidor. */
export type ReportTarget = {
  targetType: ReportTargetType;
  /** Id del mensaje o username del usuario. */
  targetRef: string;
  /** Extracto y autor del mensaje; se omite para usuarios. */
  context?: string;
  channelId?: string;
  /** Cómo se muestra en el modal ("el mensaje de @nico", "@nico"). */
  label: string;
};

type ReportModalInput = {
  serverId: string;
  repository: ServerRepository;
};

/**
 * Alta de un reporte desde el menú de un mensaje o de un miembro. Maneja el
 * motivo, el envío y el error de duplicado (CA2).
 */
export function useReportModal({serverId, repository}: ReportModalInput) {
  const [target, setTarget] = useState<ReportTarget | null>(null);
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const open = useCallback((next: ReportTarget) => {
    setTarget(next);
    setReason('');
    setError(null);
  }, []);

  const close = useCallback(() => {
    setTarget(null);
    setReason('');
    setError(null);
  }, []);

  const submit = useCallback(async (): Promise<boolean> => {
    if (!target) return false;

    const trimmed = reason.trim();
    if (!trimmed) {
      setError('Describí el motivo del reporte.');
      return false;
    }

    setSubmitting(true);
    setError(null);
    try {
      if (target.channelId) {
        await repository.createReport(
          serverId,
          target.targetType,
          target.targetRef,
          trimmed,
          target.context,
          target.channelId,
        );
      } else {
        await repository.createReport(
          serverId,
          target.targetType,
          target.targetRef,
          trimmed,
          target.context,
        );
      }
      setTarget(null);
      setReason('');
      return true;
    } catch (caught) {
      setError(
        caught instanceof ReportAlreadyPendingError
          ? caught.message
          : 'No se pudo enviar el reporte. Intentá de nuevo.',
      );
      return false;
    } finally {
      setSubmitting(false);
    }
  }, [repository, serverId, target, reason]);

  return {target, reason, setReason, submitting, error, open, close, submit};
}
