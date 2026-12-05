import {
  InvalidTwoFactorCodeError,
  TwoFactorChallengeExpiredError,
} from '@discordia/contracts';

import {
  InvalidTwoFactorLoginCodeError,
  TwoFactorLoginExpiredError,
  type TwoFactorLoginOutcome,
  type TwoFactorLoginRepository,
} from '../model/TwoFactorModel';

export type VerifyTwoFactor = (code: string) => Promise<TwoFactorLoginOutcome>;

export class HttpTwoFactorLoginRepository implements TwoFactorLoginRepository {
  private readonly verifyTwoFactor: VerifyTwoFactor;
  private readonly cancelTwoFactor: () => void;

  constructor(verifyTwoFactor: VerifyTwoFactor, cancelTwoFactor: () => void) {
    this.verifyTwoFactor = verifyTwoFactor;
    this.cancelTwoFactor = cancelTwoFactor;
  }

  async verify(code: string): Promise<TwoFactorLoginOutcome> {
    try {
      return await this.verifyTwoFactor(code);
    } catch (error) {
      if (error instanceof InvalidTwoFactorCodeError) {
        throw new InvalidTwoFactorLoginCodeError();
      }
      if (error instanceof TwoFactorChallengeExpiredError) {
        throw new TwoFactorLoginExpiredError(error.attemptsExceeded);
      }
      throw error;
    }
  }

  cancel(): void {
    this.cancelTwoFactor();
  }
}
