import {
  FederatedProviderUnavailableError,
  InvalidCredentialsError,
} from '@discordia/contracts';

import {HttpGoogleLoginRepository} from '../data/HttpGoogleLoginRepository';
import {
  GoogleLoginRejectedError,
  GoogleLoginUnavailableError,
} from '../model/GoogleLogin';

describe('HttpGoogleLoginRepository', () => {
  it('delega el idToken en signInWithGoogle', async () => {
    const signInWithGoogle = jest.fn().mockResolvedValue(undefined);

    await new HttpGoogleLoginRepository(signInWithGoogle).loginWithGoogle('t');

    expect(signInWithGoogle).toHaveBeenCalledWith('t');
  });

  it('traduce proveedor no disponible', async () => {
    const repository = new HttpGoogleLoginRepository(
      jest.fn().mockRejectedValue(new FederatedProviderUnavailableError()),
    );

    await expect(repository.loginWithGoogle('t')).rejects.toBeInstanceOf(
      GoogleLoginUnavailableError,
    );
  });

  it('traduce identidad rechazada', async () => {
    const repository = new HttpGoogleLoginRepository(
      jest.fn().mockRejectedValue(new InvalidCredentialsError()),
    );

    await expect(repository.loginWithGoogle('t')).rejects.toBeInstanceOf(
      GoogleLoginRejectedError,
    );
  });
});
