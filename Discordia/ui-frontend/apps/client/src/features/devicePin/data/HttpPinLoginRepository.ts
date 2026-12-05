import {
  DevicePinNotConfiguredError,
  InvalidCredentialsError,
  PinLockedError,
} from '@discordia/contracts';

import {
  InvalidPinError,
  PinBlockedError,
  type PinLoginRepository,
} from '../model/DevicePinModel';

export type SignInWithPin = (pin: string) => Promise<void>;

export class HttpPinLoginRepository implements PinLoginRepository {
  private readonly signInWithPin: SignInWithPin;

  constructor(signInWithPin: SignInWithPin) {
    this.signInWithPin = signInWithPin;
  }

  async loginWithPin(pin: string): Promise<void> {
    try {
      await this.signInWithPin(pin);
    } catch (error) {
      if (error instanceof PinLockedError) {
        throw new PinBlockedError();
      }
      // Un PIN de otro dispositivo o un secreto inválido llegan como credenciales
      // inválidas: el gateway no distingue los casos para no dar pistas.
      if (error instanceof InvalidCredentialsError) {
        throw new InvalidPinError();
      }
      if (error instanceof DevicePinNotConfiguredError) {
        throw new InvalidPinError(
          'Este dispositivo no tiene un PIN configurado.',
        );
      }
      throw error;
    }
  }
}
