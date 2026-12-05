import type {RegisterCredentials} from './RegisterModel';

export interface RegisterRepository {
  register(credentials: RegisterCredentials): Promise<void>;
}
