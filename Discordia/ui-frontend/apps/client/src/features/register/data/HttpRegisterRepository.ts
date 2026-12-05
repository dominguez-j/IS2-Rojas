import type {RegisterCredentials} from '../model/RegisterModel';
import type {RegisterRepository} from '../model/RegisterRepository';

export type SignUp = (input: {
  email: string;
  username: string;
  password: string;
}) => Promise<void>;

export class HttpRegisterRepository implements RegisterRepository {
  private readonly signUp: SignUp;

  constructor(signUp: SignUp) {
    this.signUp = signUp;
  }

  async register(credentials: RegisterCredentials): Promise<void> {
    await this.signUp({
      email: credentials.email,
      username: credentials.username,
      password: credentials.password,
    });
  }
}
