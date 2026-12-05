import {LoginCredentials} from './LoginModel';

/** `two-factor-required`: la contraseña fue correcta y falta el segundo factor. */
export type LoginOutcome = 'authenticated' | 'two-factor-required';

export interface LoginRepository {
  login: (credentials: LoginCredentials) => Promise<LoginOutcome>;
}
