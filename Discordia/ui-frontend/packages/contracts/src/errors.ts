export class InvalidLoginCredentialsError extends Error {
  constructor(message = 'El email o la contraseña son inválidos') {
    super(message);
    this.name = 'InvalidLoginCredentialsError';
  }
}

export class EmailAlreadyExistsError extends Error {
  constructor(message = 'El email indicado ya está registrado') {
    super(message);
    this.name = 'EmailAlreadyExistsError';
  }
}

export class UsernameAlreadyExistsError extends Error {
  constructor(message = 'El nombre de usuario indicado ya está registrado') {
    super(message);
    this.name = 'UsernameAlreadyExistsError';
  }
}

export class InvalidCredentialsError extends Error {
  constructor(message = 'Invalid credentials') {
    super(message);
    this.name = 'InvalidCredentialsError';
  }
}

export class InvalidRefreshTokenError extends Error {
  constructor(message = 'Invalid refresh token') {
    super(message);
    this.name = 'InvalidRefreshTokenError';
  }
}

export class FederatedProviderUnavailableError extends Error {
  constructor(message = 'Federated identity provider unavailable') {
    super(message);
    this.name = 'FederatedProviderUnavailableError';
  }
}

/** El gateway responde `423`: tras 5 PIN incorrectos el ingreso por PIN queda bloqueado 5 minutos. */
export class PinLockedError extends Error {
  constructor(message = 'PIN locked') {
    super(message);
    this.name = 'PinLockedError';
  }
}

export class DevicePinNotConfiguredError extends Error {
  constructor(message = 'Device PIN not configured') {
    super(message);
    this.name = 'DevicePinNotConfiguredError';
  }
}

/** El gateway rechazó el código del segundo factor (`400`): incorrecto, vencido o ya usado. */
export class InvalidTwoFactorCodeError extends Error {
  constructor(message = 'Invalid two-factor code') {
    super(message);
    this.name = 'InvalidTwoFactorCodeError';
  }
}

/**
 * El desafío del segundo factor ya no sirve (`401`): venció, se usó o se
 * agotaron los 5 intentos. Hay que volver a ingresar email y contraseña.
 */
export class TwoFactorChallengeExpiredError extends Error {
  readonly attemptsExceeded: boolean;

  constructor(
    attemptsExceeded = false,
    message = 'Two-factor challenge expired',
  ) {
    super(message);
    this.name = 'TwoFactorChallengeExpiredError';
    this.attemptsExceeded = attemptsExceeded;
  }
}
