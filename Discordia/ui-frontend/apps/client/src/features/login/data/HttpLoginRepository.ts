import {
  InvalidCredentialsError,
  InvalidLoginCredentialsError,
} from '@discordia/contracts';

import type {LoginCredentials} from '../model/LoginModel';
import type {LoginOutcome, LoginRepository} from '../model/LoginRepository';

export type SignIn = (
  identifier: string,
  password: string,
) => Promise<LoginOutcome>;

export class HttpLoginRepository implements LoginRepository {
  private readonly signIn: SignIn;

  constructor(signIn: SignIn) {
    this.signIn = signIn;
  }

  async login(credentials: LoginCredentials): Promise<LoginOutcome> {
    try {
      return await this.signIn(credentials.identifier, credentials.password);
    } catch (error) {
      if (error instanceof InvalidCredentialsError) {
        throw new InvalidLoginCredentialsError();
      }
      throw error;
    }
  }
}
