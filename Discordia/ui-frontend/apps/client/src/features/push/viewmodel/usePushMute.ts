import {useEffect, useRef, useState} from 'react';

import type {
  PushMuteRepository,
  PushMuteStatus,
  PushMuteTarget,
} from '../model/PushMute';

export function usePushMute(
  repository: PushMuteRepository,
  target: PushMuteTarget,
) {
  const [status, setStatus] = useState<PushMuteStatus | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [saving, setSaving] = useState(false);
  const mutationInProgress = useRef(false);

  useEffect(() => {
    const controller = new AbortController();
    repository
      .get(target, controller.signal)
      .then(result => {
        if (!controller.signal.aborted) setStatus(result);
      })
      .catch(() => {
        if (!controller.signal.aborted)
          setError('No se pudieron consultar las notificaciones.');
      });
    return () => controller.abort();
  }, [loadAttempt, repository, target]);

  async function update(duration: string | null) {
    if (mutationInProgress.current || !status) return;
    mutationInProgress.current = true;
    setSaving(true);
    setError(null);
    try {
      if (duration === null) {
        await repository.unmute(target);
        setStatus({muted: false, mutedUntil: null});
      } else {
        setStatus(await repository.mute(target, duration));
      }
    } catch {
      setError('No se pudieron guardar las notificaciones. Intentá de nuevo.');
    } finally {
      mutationInProgress.current = false;
      setSaving(false);
    }
  }

  function retry() {
    setError(null);
    setLoadAttempt(attempt => attempt + 1);
  }

  return {status, error, saving, update, retry};
}
