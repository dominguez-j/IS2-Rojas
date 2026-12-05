import {
  FederatedProviderUnavailableError,
  InvalidCredentialsError,
} from '@discordia/contracts';

import {
  GoogleLoginRejectedError,
  GoogleLoginUnavailableError,
  type GoogleLoginRepository,
} from '../model/GoogleLogin';

export type SignInWithGoogle = (idToken: string) => Promise<void>;

export class HttpGoogleLoginRepository implements GoogleLoginRepository {
  private readonly signInWithGoogle: SignInWithGoogle;

  constructor(signInWithGoogle: SignInWithGoogle) {
    this.signInWithGoogle = signInWithGoogle;
  }

  async loginWithGoogle(idToken: string): Promise<void> {
    try {
      await this.signInWithGoogle(idToken);
    } catch (error) {
      if (error instanceof FederatedProviderUnavailableError) {
        throw new GoogleLoginUnavailableError();
      }
      if (error instanceof InvalidCredentialsError) {
        throw new GoogleLoginRejectedError();
      }
      throw error;
    }
  }
}
