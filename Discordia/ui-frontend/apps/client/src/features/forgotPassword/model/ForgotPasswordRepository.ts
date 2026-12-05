import {ForgotPasswordCredentials} from './ForgotPasswordModel';

export interface ForgotPasswordRepository {
  forgotPassword(credentials: ForgotPasswordCredentials): Promise<void>;
}
