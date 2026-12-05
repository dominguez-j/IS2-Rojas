import {ApiError} from '@discordia/api-client';

import {HttpPinSetupRepository} from '../data/HttpPinSetupRepository';
import {
  PinInvalidTwoFactorCodeError,
  PinRequiresPasswordError,
  PinWrongPasswordError,
  TwoFactorCodeRequiredError,
} from '../model/DevicePinModel';

const INPUT = {pin: '482915', password: 'Password123'};

function rejectingWith(status: number, detail: string) {
  return new HttpPinSetupRepository(
    jest.fn().mockRejectedValue(new ApiError(status, {status, detail})),
  );
}

describe('HttpPinSetupRepository', () => {
  it('manda el PIN con la contraseña y el código', async () => {
    const configure = jest.fn().mockResolvedValue(undefined);

    await new HttpPinSetupRepository(configure).configurePin({
      ...INPUT,
      twoFactorCode: '123456',
    });

    expect(configure).toHaveBeenCalledWith({...INPUT, twoFactorCode: '123456'});
  });

  it.each([
    [400, 'invalid_password', PinWrongPasswordError],
    [400, 'two_factor_code_required', TwoFactorCodeRequiredError],
    [400, 'invalid_two_factor_code', PinInvalidTwoFactorCodeError],
    [409, 'pin_requires_password', PinRequiresPasswordError],
  ])('traduce %i %s', async (status, detail, expected) => {
    await expect(
      rejectingWith(status, detail).configurePin(INPUT),
    ).rejects.toBeInstanceOf(expected);
  });

  it('deja pasar los errores que no reconoce', async () => {
    await expect(
      rejectingWith(500, 'boom').configurePin(INPUT),
    ).rejects.toBeInstanceOf(ApiError);
  });
});
