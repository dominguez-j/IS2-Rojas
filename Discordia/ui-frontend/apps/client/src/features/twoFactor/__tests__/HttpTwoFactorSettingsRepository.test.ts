import {ApiClient} from '@discordia/api-client';

import {HttpTwoFactorSettingsRepository} from '../data/HttpTwoFactorSettingsRepository';
import {
  InvalidSetupCodeError,
  TwoFactorRequiresPasswordError,
  TwoFactorStateChangedError,
  WrongPasswordError,
} from '../model/TwoFactorModel';

function response(status: number, body?: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => (body === undefined ? '' : JSON.stringify(body)),
  };
}

function setup(status: number, body?: unknown) {
  const fetchFn = jest.fn().mockResolvedValue(response(status, body));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  return {repository: new HttpTwoFactorSettingsRepository(client), fetchFn};
}

const problem = (status: number, detail: string) => ({
  status,
  detail,
  title: 'x',
  type: 'about:blank',
});

describe('HttpTwoFactorSettingsRepository', () => {
  it('consulta el estado', async () => {
    const {repository, fetchFn} = setup(200, {
      enabled: true,
      remainingRecoveryCodes: 7,
    });

    await expect(repository.getStatus()).resolves.toEqual({
      enabled: true,
      remainingRecoveryCodes: 7,
    });
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/two-factor',
      expect.objectContaining({method: 'GET'}),
    );
  });

  it('inicia la activación', async () => {
    const setupBody = {
      secret: 'JBSWY3DP',
      otpauthUri: 'otpauth://totp/Discordia:nova?secret=JBSWY3DP',
    };
    const {repository, fetchFn} = setup(201, setupBody);

    await expect(repository.startSetup()).resolves.toEqual(setupBody);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/two-factor/setup',
      expect.objectContaining({method: 'POST'}),
    );
  });

  it('confirma y devuelve los códigos de recuperación', async () => {
    const {repository, fetchFn} = setup(200, {
      recoveryCodes: ['aaaa-bbbb', 'cccc-dddd'],
    });

    await expect(repository.confirmSetup('123456')).resolves.toEqual([
      'aaaa-bbbb',
      'cccc-dddd',
    ]);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/two-factor/confirmation',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({code: '123456'}),
      }),
    );
  });

  it('desactiva con la contraseña en el body del DELETE', async () => {
    const {repository, fetchFn} = setup(204);

    await repository.disable('Abcd1234');

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/two-factor',
      expect.objectContaining({
        method: 'DELETE',
        body: JSON.stringify({password: 'Abcd1234'}),
      }),
    );
  });

  it('regenera los códigos con la contraseña', async () => {
    const {repository, fetchFn} = setup(200, {recoveryCodes: ['eeee-ffff']});

    await expect(
      repository.regenerateRecoveryCodes('Abcd1234'),
    ).resolves.toEqual(['eeee-ffff']);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/two-factor/recovery-codes',
      expect.objectContaining({method: 'POST'}),
    );
  });

  it.each([
    [
      400,
      'invalid_password',
      WrongPasswordError,
      (r: HttpTwoFactorSettingsRepository) => r.disable('x'),
    ],
    [
      400,
      'invalid_two_factor_code',
      InvalidSetupCodeError,
      (r: HttpTwoFactorSettingsRepository) => r.confirmSetup('000000'),
    ],
    [
      409,
      'two_factor_requires_password',
      TwoFactorRequiresPasswordError,
      (r: HttpTwoFactorSettingsRepository) => r.startSetup(),
    ],
    [
      409,
      'two_factor_already_enabled',
      TwoFactorStateChangedError,
      (r: HttpTwoFactorSettingsRepository) => r.startSetup(),
    ],
  ])('traduce %i %s', async (status, detail, expected, call) => {
    const {repository} = setup(status, problem(status, detail));

    await expect(call(repository)).rejects.toBeInstanceOf(expected);
  });
});
