import {
  InvalidTwoFactorCodeError,
  TwoFactorChallengeExpiredError,
} from '@discordia/contracts';

import {HttpTwoFactorLoginRepository} from '../data/HttpTwoFactorLoginRepository';
import {
  InvalidTwoFactorLoginCodeError,
  TwoFactorLoginExpiredError,
} from '../model/TwoFactorModel';

describe('HttpTwoFactorLoginRepository', () => {
  it('devuelve si se usó un código de recuperación', async () => {
    const verify = jest
      .fn()
      .mockResolvedValue({recoveryCodeUsed: true, remainingRecoveryCodes: 9});
    const repository = new HttpTwoFactorLoginRepository(verify, jest.fn());

    await expect(repository.verify('k7mq-2xpd')).resolves.toEqual({
      recoveryCodeUsed: true,
      remainingRecoveryCodes: 9,
    });
    expect(verify).toHaveBeenCalledWith('k7mq-2xpd');
  });

  it('traduce un código rechazado', async () => {
    const repository = new HttpTwoFactorLoginRepository(
      jest.fn().mockRejectedValue(new InvalidTwoFactorCodeError()),
      jest.fn(),
    );

    await expect(repository.verify('000000')).rejects.toBeInstanceOf(
      InvalidTwoFactorLoginCodeError,
    );
  });

  it('distingue los intentos agotados del desafío vencido', async () => {
    const exhausted = new HttpTwoFactorLoginRepository(
      jest.fn().mockRejectedValue(new TwoFactorChallengeExpiredError(true)),
      jest.fn(),
    );
    const expired = new HttpTwoFactorLoginRepository(
      jest.fn().mockRejectedValue(new TwoFactorChallengeExpiredError(false)),
      jest.fn(),
    );

    await expect(exhausted.verify('000000')).rejects.toThrow(
      'Superaste los intentos',
    );
    await expect(expired.verify('000000')).rejects.toThrow(
      'La verificación venció',
    );
    await expect(expired.verify('000000')).rejects.toBeInstanceOf(
      TwoFactorLoginExpiredError,
    );
  });

  it('cancelar descarta el login pendiente', () => {
    const cancel = jest.fn();
    new HttpTwoFactorLoginRepository(jest.fn(), cancel).cancel();

    expect(cancel).toHaveBeenCalled();
  });
});
