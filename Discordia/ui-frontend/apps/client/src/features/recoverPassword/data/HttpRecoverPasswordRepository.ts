import type {RecoverPasswordCredentials} from '../model/RecoverPasswordModel';
import type {RecoverPasswordRepository} from '../model/RecoverPasswordRepository';

export type RecoverPasswordFn = (
  token: string,
  newPassword: string,
) => Promise<void>;

export class HttpRecoverPasswordRepository implements RecoverPasswordRepository {
  private readonly recoverPasswordFn: RecoverPasswordFn;

  constructor(recoverPasswordFn: RecoverPasswordFn) {
    this.recoverPasswordFn = recoverPasswordFn;
  }

  async recoverPassword(
    credentials: RecoverPasswordCredentials,
  ): Promise<void> {
    await this.recoverPasswordFn(credentials.token, credentials.newPassword);
  }
}
