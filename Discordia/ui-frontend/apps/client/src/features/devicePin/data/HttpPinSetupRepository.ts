import {ApiError} from '@discordia/api-client';
import type {ConfigureDevicePinInput} from '@discordia/auth';
import type {ProblemDetail} from '@discordia/contracts';

import {
  PinInvalidTwoFactorCodeError,
  PinRequiresPasswordError,
  PinWrongPasswordError,
  TwoFactorCodeRequiredError,
  type PinSetupInput,
  type PinSetupRepository,
} from '../model/DevicePinModel';

export type ConfigureDevicePin = (
  input: ConfigureDevicePinInput,
) => Promise<void>;

/**
 * user-service distingue los rechazos de la reautenticación por el `detail` del ProblemDetail.
 * Son `400` y no `401` para que el `ApiClient` no los tome como sesión vencida.
 */
const ERRORS_BY_DETAIL: Record<string, () => Error> = {
  invalid_password: () => new PinWrongPasswordError(),
  two_factor_code_required: () => new TwoFactorCodeRequiredError(),
  invalid_two_factor_code: () => new PinInvalidTwoFactorCodeError(),
  pin_requires_password: () => new PinRequiresPasswordError(),
};

export class HttpPinSetupRepository implements PinSetupRepository {
  private readonly configureDevicePin: ConfigureDevicePin;

  constructor(configureDevicePin: ConfigureDevicePin) {
    this.configureDevicePin = configureDevicePin;
  }

  async configurePin(input: PinSetupInput): Promise<void> {
    try {
      await this.configureDevicePin(input);
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.status === 400 || error.status === 409)
      ) {
        const detail = (error.body as ProblemDetail | undefined)?.detail;
        const known = detail ? ERRORS_BY_DETAIL[detail] : undefined;
        if (known) {
          throw known();
        }
      }
      throw error;
    }
  }
}
