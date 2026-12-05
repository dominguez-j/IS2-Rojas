import type {
  AttachmentReservation,
  AttachmentSendAttempt,
  AttachmentUploadStatus,
} from '@discordia/contracts';
import * as Crypto from 'expo-crypto';
import type {DocumentPickerAsset} from 'expo-document-picker';
import {useEffect, useRef, useState} from 'react';

import {transferAttachment} from './data/transferAttachment';

type BoundAttachment = {
  message: {id: string; attachment?: {status: 'pending' | 'confirmed'}};
  reservation: AttachmentReservation;
};
type BindAttachment = (
  attempt: AttachmentSendAttempt,
) => Promise<BoundAttachment>;
type AttachmentCheck = {
  checkAttachment(
    uploadId: string,
    messageId: string,
  ): Promise<AttachmentUploadStatus>;
};
type Step =
  | 'binding'
  | 'uploading'
  | 'checking'
  | 'bind_failed'
  | 'retry'
  | 'verify'
  | 'expired'
  | 'denied'
  | 'closed'
  | 'binding_expired';
type Job = {
  file: DocumentPickerAsset;
  attempt: AttachmentSendAttempt;
  bind: BindAttachment;
  onLinked: () => void;
  abort: AbortController;
  linked?: BoundAttachment;
  step: Step;
};

export type AttachmentTransferControls = {
  start(file: DocumentPickerAsset, onLinked: () => void): void;
  progress?: {
    filename: string;
    message: string;
    busy: boolean;
    holdsDraft: boolean;
    action?: {label: string; run: () => void};
    dismiss?: {label: string; run: () => void};
  };
};

const messages: Record<Step, string> = {
  binding: 'Vinculando el archivo al mensaje…',
  uploading: 'Subiendo el archivo…',
  checking: 'Verificando el archivo…',
  bind_failed:
    'No se pudo confirmar el vínculo del archivo. Podés reintentar el mismo envío.',
  retry: 'La carga se interrumpió. Podés reintentar la carga de este mensaje.',
  verify: 'La confirmación del archivo todavía no está disponible.',
  expired:
    'Venció la autorización de carga. Podés verificar el archivo o enviarlo en un mensaje nuevo.',
  denied:
    'GCS rechazó la carga. Podés verificar el archivo o enviarlo en un mensaje nuevo.',
  closed:
    'La reserva se cerró. Para compartir el archivo, envialo en un mensaje nuevo.',
  binding_expired:
    'Venció la reserva. Revisá si el mensaje ya aparece antes de volver a enviarlo.',
};

export function useAttachmentTransfers(
  checker: AttachmentCheck | undefined,
  notify: (message: string) => void,
) {
  const jobs = useRef(new Map<string, Job>());
  const [view, setView] = useState<{
    checker: AttachmentCheck | undefined;
    progress: Record<string, {filename: string; step: Step}>;
  }>({checker, progress: {}});

  useEffect(() => {
    const activeJobs = jobs.current;
    return () => {
      for (const job of activeJobs.values()) job.abort.abort();
      activeJobs.clear();
    };
  }, [checker]);

  function publish(scope: string, job?: Job) {
    setView(current => {
      const progress = current.checker === checker ? {...current.progress} : {};
      if (job) progress[scope] = {filename: job.file.name, step: job.step};
      else delete progress[scope];
      return {checker, progress};
    });
  }

  function active(scope: string, job: Job) {
    return jobs.current.get(scope) === job && !job.abort.signal.aborted;
  }

  function setStep(scope: string, job: Job, step: Step) {
    if (!active(scope, job)) return;
    job.step = step;
    publish(scope, job);
  }

  function remove(scope: string, job: Job) {
    if (!active(scope, job)) return;
    jobs.current.delete(scope);
    job.abort.abort();
    publish(scope);
  }

  async function verify(
    scope: string,
    job: Job,
    fallback: 'verify' | 'expired' | 'denied',
  ) {
    if (!checker || !job.linked || !active(scope, job)) return;
    setStep(scope, job, 'checking');
    try {
      const status = await checker.checkAttachment(
        job.linked.reservation.uploadId,
        job.linked.message.id,
      );
      if (!active(scope, job)) return;
      if (status === 'confirmed') {
        remove(scope, job);
        notify('Archivo confirmado.');
      } else {
        setStep(scope, job, status === 'closed' ? 'closed' : fallback);
      }
    } catch (error) {
      const closed =
        error instanceof Error &&
        'code' in error &&
        error.code === 'attachment_unavailable';
      setStep(scope, job, closed ? 'closed' : fallback);
    }
  }

  async function upload(scope: string, job: Job, linked: BoundAttachment) {
    setStep(scope, job, 'uploading');
    const result = await transferAttachment(
      linked.reservation,
      job.file,
      job.abort.signal,
    );
    if (!active(scope, job)) return;
    if (result === 'uploaded') {
      remove(scope, job);
      notify('Archivo cargado. Esperando confirmación.');
    } else if (
      result === 'verify' ||
      result === 'expired' ||
      result === 'denied'
    ) {
      await verify(scope, job, result);
    } else if (result === 'retry') {
      setStep(scope, job, 'retry');
    }
  }

  async function bindAndUpload(scope: string, job: Job) {
    setStep(scope, job, 'binding');
    let linked: BoundAttachment;
    try {
      linked = await job.bind(job.attempt);
    } catch (error) {
      if (!active(scope, job)) return;
      const code =
        error instanceof Error && 'code' in error ? error.code : null;
      if (
        code === 'upload_expired' ||
        code === 'attachment_reservation_expired'
      ) {
        setStep(scope, job, 'binding_expired');
      } else if (
        code === 'blocked_word' ||
        code === 'forbidden' ||
        code === 'invalid_payload' ||
        (error instanceof Error && error.name === 'MessageBlockedError')
      ) {
        remove(scope, job);
        notify('MS rechazó el envío. Revisá el mensaje y los permisos.');
      } else {
        setStep(scope, job, 'bind_failed');
      }
      return;
    }
    if (!active(scope, job)) return;
    job.linked = linked;
    job.onLinked();
    if (linked.message.attachment?.status === 'confirmed') {
      remove(scope, job);
      notify('Archivo confirmado.');
      return;
    }
    await upload(scope, job, linked);
  }

  function forComposer(
    scope: string,
    bind?: BindAttachment,
  ): AttachmentTransferControls | undefined {
    if (!checker || !bind) return undefined;
    const selected =
      view.checker === checker ? view.progress[scope] : undefined;

    function retry() {
      const job = jobs.current.get(scope);
      if (!job) return;
      if (job.step === 'bind_failed') void bindAndUpload(scope, job);
      else if (job.step === 'retry' && job.linked)
        void upload(scope, job, job.linked);
      else if (
        job.step === 'verify' ||
        job.step === 'expired' ||
        job.step === 'denied'
      ) {
        void verify(scope, job, job.step);
      }
    }
    const busy =
      selected?.step === 'binding' ||
      selected?.step === 'uploading' ||
      selected?.step === 'checking';
    const action =
      selected?.step === 'bind_failed'
        ? 'Reintentar envío'
        : selected?.step === 'retry'
          ? 'Reintentar carga'
          : selected?.step === 'verify' ||
              selected?.step === 'expired' ||
              selected?.step === 'denied'
            ? 'Verificar archivo'
            : null;

    return {
      start(file, onLinked) {
        if (jobs.current.has(scope)) return;
        const attempt = {
          requestId: Crypto.randomUUID(),
          nonce: Crypto.randomUUID(),
          filename: file.name,
        };
        const job: Job = {
          file,
          attempt,
          bind,
          onLinked,
          abort: new AbortController(),
          step: 'binding',
        };
        jobs.current.set(scope, job);
        void bindAndUpload(scope, job);
      },
      ...(selected
        ? {
            progress: {
              filename: selected.filename,
              message: messages[selected.step],
              busy,
              holdsDraft:
                selected.step === 'binding' ||
                selected.step === 'bind_failed' ||
                selected.step === 'binding_expired',
              ...(action ? {action: {label: action, run: retry}} : {}),
              ...(selected.step === 'uploading' || !busy
                ? {
                    dismiss: {
                      label:
                        selected.step === 'uploading'
                          ? 'Cancelar carga'
                          : 'Descartar aviso',
                      run: () => {
                        const job = jobs.current.get(scope);
                        if (job) remove(scope, job);
                      },
                    },
                  }
                : {}),
            },
          }
        : {}),
    };
  }

  return forComposer;
}
