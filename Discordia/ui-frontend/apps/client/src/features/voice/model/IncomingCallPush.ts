export type IncomingCallAction = 'open' | 'join' | 'reject';

export interface IncomingCallPush {
  callId: string;
  recipient: string;
  environment: string;
  expiresAt: number;
  action: IncomingCallAction;
}

export const INCOMING_CALL_CATEGORY = 'incoming_call';
export const JOIN_INCOMING_CALL = 'join-call';
export const REJECT_INCOMING_CALL = 'reject-call';

const CALL_ID = /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i;
const USERNAME = /^[a-z0-9._-]{3,22}$/;

export function readIncomingCallPush(
  value: unknown,
  action?: unknown,
): IncomingCallPush | null {
  if (!value || typeof value !== 'object') return null;
  const data = value as Record<string, unknown>;
  const recipient =
    typeof data.recipientUsername === 'string'
      ? data.recipientUsername.trim().toLowerCase()
      : '';
  const expiresAt =
    typeof data.expiresAt === 'string' ? Date.parse(data.expiresAt) : NaN;
  if (
    data.scope !== 'call' ||
    typeof data.callId !== 'string' ||
    !CALL_ID.test(data.callId) ||
    !USERNAME.test(recipient) ||
    typeof data.environment !== 'string' ||
    !data.environment ||
    !Number.isFinite(expiresAt)
  )
    return null;

  return {
    callId: data.callId.toLowerCase(),
    recipient,
    environment: data.environment,
    expiresAt,
    action:
      action === JOIN_INCOMING_CALL
        ? 'join'
        : action === REJECT_INCOMING_CALL
          ? 'reject'
          : 'open',
  };
}
