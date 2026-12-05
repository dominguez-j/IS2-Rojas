export type ServerInvitation = {
  token: string;
  expiresAt: string | null;
  maxUses: number | null;
};

export type ActiveServerInvitation = {
  invitationId: string;
  createdBy: string;
  createdAt: string;
  expiresAt: string | null;
  maxUses: number | null;
  useCount: number;
};

/** `0` en cualquiera de los dos campos significa "sin límite". */
export type InvitationOptions = {
  maxAgeSeconds: number;
  maxUses: number;
};

const HOUR = 60 * 60;
const DAY = 24 * HOUR;

export const DEFAULT_INVITATION_OPTIONS: InvitationOptions = {
  maxAgeSeconds: 7 * DAY,
  maxUses: 0,
};

export const EXPIRATION_OPTIONS = [
  {label: '30 minutos', value: 30 * 60},
  {label: '1 hora', value: HOUR},
  {label: '6 horas', value: 6 * HOUR},
  {label: '12 horas', value: 12 * HOUR},
  {label: '1 día', value: DAY},
  {label: '7 días', value: 7 * DAY},
  {label: 'Nunca', value: 0},
] as const;

export const MAX_USES_OPTIONS = [
  {label: 'Sin límite', value: 0},
  {label: '1 uso', value: 1},
  {label: '5 usos', value: 5},
  {label: '10 usos', value: 10},
  {label: '25 usos', value: 25},
  {label: '50 usos', value: 50},
  {label: '100 usos', value: 100},
] as const;

export function describeInvitationLimits(options: InvitationOptions): string {
  const expiration = EXPIRATION_OPTIONS.find(
    option => option.value === options.maxAgeSeconds,
  );
  const expires =
    options.maxAgeSeconds === 0 || !expiration
      ? 'El enlace no vence'
      : `El enlace vence en ${expiration.label}`;
  const uses =
    options.maxUses === 0
      ? 'no tiene límite de usos'
      : options.maxUses === 1
        ? 'se puede usar 1 vez'
        : `se puede usar ${options.maxUses} veces`;
  return `${expires} y ${uses}.`;
}
