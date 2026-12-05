import {useContext, useEffect, useRef} from 'react';

import {getEnvironment} from '@discordia/config';
import {useToast} from '@discordia/design-system';

import {canJoinFromNotification} from '../data/canJoinFromNotification';
import type {IncomingCallPush} from '../model/IncomingCallPush';
import {IncomingCallPushContext} from '../viewmodel/incomingCallPushContext';
import {usePrivateCalls} from '../viewmodel/usePrivateCalls';

export function IncomingCallPushHandler({username}: {username: string | null}) {
  const context = useContext(IncomingCallPushContext);
  if (!context?.pending || !username) return null;
  return (
    <PendingIncomingCall
      username={username}
      pending={context.pending}
      clear={context.clear}
    />
  );
}

function PendingIncomingCall({
  username,
  pending,
  clear,
}: {
  username: string;
  pending: IncomingCallPush;
  clear: (intent: IncomingCallPush) => void;
}) {
  const {openFromPush} = usePrivateCalls();
  const {showToast} = useToast();
  const notified = useRef<IncomingCallPush | null>(null);

  useEffect(() => {
    if (
      pending.expiresAt <= Date.now() ||
      pending.environment !== getEnvironment()
    ) {
      showToast({message: 'La llamada ya no está disponible.'});
      clear(pending);
      return;
    }
    if (pending.recipient !== username.toLowerCase()) {
      if (notified.current !== pending) {
        notified.current = pending;
        showToast({
          message: `Cambiá a la cuenta ${pending.recipient} para abrir la llamada.`,
        });
      }
      return;
    }

    let active = true;
    const handle = async () => {
      const mayJoin =
        pending.action === 'join' && (await canJoinFromNotification());
      if (!active) return;
      const result = await openFromPush(pending, mayJoin, () => active);
      if (!active) return;
      if (result === 'unavailable')
        showToast({message: 'La llamada ya no está disponible.'});
      if (result === 'failed')
        showToast({message: 'No se pudo abrir la llamada.'});
      if (result === 'busy')
        showToast({message: 'Ya tenés una llamada en curso.'});
      clear(pending);
    };
    void handle();
    return () => {
      active = false;
    };
  }, [clear, openFromPush, pending, showToast, username]);

  return null;
}
