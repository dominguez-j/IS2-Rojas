export type AttachmentTarget =
  | {channelId: string; recipientUsername?: never}
  | {recipientUsername: string; channelId?: never};

export type AttachmentSendAttempt = Readonly<{
  filename: string;
  requestId: string;
  nonce: string;
}>;

export type AttachmentReservation = Readonly<{
  uploadId: string;
  method: 'PUT';
  url: string;
  headers: Readonly<Record<string, string>>;
  expiresAt: string;
}>;

export type AttachmentUploadStatus = 'pending' | 'confirmed' | 'closed';

export type MessageAttachment = Readonly<{
  uploadId: string;
  filename?: string;
  status: 'pending' | 'confirmed';
}>;

export type AttachmentSendResult<Message> = Readonly<{
  message: Message;
  reservation: AttachmentReservation;
}>;

const uuid = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/iu;
const headerName = /^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/u;

function record(value: unknown): Record<string, unknown> | null {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

export function parseMessageAttachment(
  value: unknown,
): MessageAttachment | undefined {
  const attachment = record(value);
  if (!attachment) return undefined;

  const {uploadId, filename, status} = attachment;
  if (
    typeof uploadId !== 'string' ||
    !uuid.test(uploadId) ||
    (status !== 'pending' && status !== 'confirmed')
  ) {
    return undefined;
  }
  return {
    uploadId,
    status,
    ...(typeof filename === 'string' && filename.trim() ? {filename} : {}),
  };
}

export function parseAttachmentReservation(
  value: unknown,
): AttachmentReservation | null {
  const grant = record(value);
  if (!grant) return null;

  const {uploadId, method, url, expiresAt} = grant;
  const headers = record(grant.headers);
  if (
    typeof uploadId !== 'string' ||
    !uuid.test(uploadId) ||
    method !== 'PUT' ||
    typeof url !== 'string' ||
    typeof expiresAt !== 'string' ||
    !Number.isFinite(Date.parse(expiresAt)) ||
    !headers
  ) {
    return null;
  }
  const entries = Object.entries(headers);
  if (
    !entries.every(
      ([key, val]) =>
        headerName.test(key) && typeof val === 'string' && !/[\r\n]/u.test(val),
    )
  ) {
    return null;
  }

  try {
    const parsed = new URL(url);
    if (
      parsed.protocol !== 'https:' ||
      parsed.username ||
      parsed.password ||
      parsed.hash
    ) {
      return null;
    }
  } catch {
    return null;
  }
  return {
    uploadId,
    method,
    url,
    headers: Object.fromEntries(entries) as Record<string, string>,
    expiresAt,
  };
}
