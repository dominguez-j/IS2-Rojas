import {createContext, useCallback, useMemo, useRef, useState} from 'react';

import type {IncomingCallPush} from '../model/IncomingCallPush';

export const IncomingCallPushContext = createContext<{
  pending: IncomingCallPush | null;
  clear: (intent: IncomingCallPush) => void;
} | null>(null);

export function useIncomingCallPushQueue() {
  const [pending, setPending] = useState<IncomingCallPush | null>(null);
  const seen = useRef(new Set<string>());
  const enqueue = useCallback((intent: IncomingCallPush) => {
    const key = JSON.stringify([
      intent.environment,
      intent.recipient,
      intent.callId,
      intent.action,
    ]);
    if (seen.current.has(key)) return;
    if (seen.current.size >= 32) seen.current.clear();
    seen.current.add(key);
    setPending(intent);
  }, []);
  const clear = useCallback((intent: IncomingCallPush) => {
    setPending(current => (current === intent ? null : current));
  }, []);
  const value = useMemo(() => ({pending, clear}), [pending, clear]);
  return {value, enqueue};
}
