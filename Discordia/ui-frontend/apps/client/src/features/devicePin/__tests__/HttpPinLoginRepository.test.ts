import {
  DevicePinNotConfiguredError,
  InvalidCredentialsError,
  PinLockedError,
} from '@discordia/contracts';

import {HttpPinLoginRepository} from '../data/HttpPinLoginRepository';
import {InvalidPinError, PinBlockedError} from '../model/DevicePinModel';

describe('HttpPinLoginRepository', () => {
  it('ingresa con el PIN', async () => {
    const signInWithPin = jest.fn().mockResolvedValue(undefined);

    await new HttpPinLoginRepository(signInWithPin).loginWithPin('482915');

    expect(signInWithPin).toHaveBeenCalledWith('482915');
  });

  it.each([
    [new PinLockedError(), PinBlockedError],
    [new InvalidCredentialsError(), InvalidPinError],
    [new DevicePinNotConfiguredError(), InvalidPinError],
  ])('traduce %p al error de la feature', async (error, expected) => {
    const repository = new HttpPinLoginRepository(
      jest.fn().mockRejectedValue(error),
    );

    await expect(repository.loginWithPin('482915')).rejects.toBeInstanceOf(
      expected,
    );
  });
});
