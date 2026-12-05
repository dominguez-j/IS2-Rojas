import type {ForgotPasswordCredentials} from '../model/ForgotPasswordModel';
import type {ForgotPasswordRepository} from '../model/ForgotPasswordRepository';

export type ForgotPasswordFn = (email: string) => Promise<void>;

export class HttpForgotPasswordRepository implements ForgotPasswordRepository {
  private readonly forgotPasswordFn: ForgotPasswordFn;

  constructor(forgotPasswordFn: ForgotPasswordFn) {
    this.forgotPasswordFn = forgotPasswordFn;
  }

  async forgotPassword(credentials: ForgotPasswordCredentials): Promise<void> {
    await this.forgotPasswordFn(credentials.email);
  }
}
