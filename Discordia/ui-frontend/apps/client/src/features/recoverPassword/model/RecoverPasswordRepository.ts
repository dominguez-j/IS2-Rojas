import {RecoverPasswordCredentials} from './RecoverPasswordModel';

export interface RecoverPasswordRepository {
  recoverPassword(credentials: RecoverPasswordCredentials): Promise<void>;
}
