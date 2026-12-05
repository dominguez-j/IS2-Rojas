export class ApiError extends Error {
  readonly status: number;
  readonly body: unknown;

  constructor(status: number, body: unknown) {
    super(`Request failed with status ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.body = body;
  }
}

/**
 * Error lanzado cuando el refresh token es inválido o vencido.
 * Indica que la sesión debe cerrarse.
 */
export class InvalidRefreshTokenError extends Error {
  readonly status: number;
  readonly body: unknown;

  constructor(status: number, body: unknown) {
    super(`Refresh token invalid or expired (status ${status})`);
    this.name = 'InvalidRefreshTokenError';
    this.status = status;
    this.body = body;
  }
}

/**
 * Error lanzado cuando el refresh falla por un error transitorio
 * (red, timeout, 5xx). La sesión NO debe cerrarse y se puede reintentar.
 */
export class TransientRefreshError extends Error {
  readonly status: number | 'network';
  readonly body: unknown;

  constructor(status: number | 'network', body: unknown) {
    const message =
      status === 'network'
        ? 'Network error during token refresh'
        : `Transient error during token refresh (status ${status})`;
    super(message);
    this.name = 'TransientRefreshError';
    this.status = status;
    this.body = body;
  }
}
