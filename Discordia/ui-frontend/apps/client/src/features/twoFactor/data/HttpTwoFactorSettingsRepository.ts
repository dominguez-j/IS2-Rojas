import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  ConfirmTwoFactorRequest,
  ProblemDetail,
  RecoveryCodesResponse,
  TwoFactorPasswordRequest,
  TwoFactorSetupResponse,
  TwoFactorStatusResponse,
} from '@discordia/contracts';

import {
  InvalidSetupCodeError,
  TwoFactorRequiresPasswordError,
  TwoFactorStateChangedError,
  WrongPasswordError,
  type TwoFactorSetup,
  type TwoFactorSettingsRepository,
  type TwoFactorStatus,
} from '../model/TwoFactorModel';

/**
 * Configuración del 2FA de la cuenta autenticada (`/users/me/two-factor`).
 * user-service distingue los rechazos por el `detail` del ProblemDetail: una
 * contraseña mal reingresada es `400` y no `401`, para que el `ApiClient` no
 * lo tome como sesión vencida.
 */
export class HttpTwoFactorSettingsRepository implements TwoFactorSettingsRepository {
  private readonly client: ApiClient;

  constructor(client: ApiClient) {
    this.client = client;
  }

  async getStatus(): Promise<TwoFactorStatus> {
    return this.client.request<TwoFactorStatusResponse>(
      Endpoints.users.twoFactor,
    );
  }

  async startSetup(): Promise<TwoFactorSetup> {
    return this.send(() =>
      this.client.request<TwoFactorSetupResponse>(
        Endpoints.users.twoFactorSetup,
        {
          method: 'POST',
        },
      ),
    );
  }

  async confirmSetup(code: string): Promise<string[]> {
    const body: ConfirmTwoFactorRequest = {code};
    const response = await this.send(() =>
      this.client.request<RecoveryCodesResponse>(
        Endpoints.users.twoFactorConfirmation,
        {
          method: 'POST',
          body,
        },
      ),
    );
    return response.recoveryCodes;
  }

  async regenerateRecoveryCodes(password: string): Promise<string[]> {
    const body: TwoFactorPasswordRequest = {password};
    const response = await this.send(() =>
      this.client.request<RecoveryCodesResponse>(
        Endpoints.users.twoFactorRecoveryCodes,
        {
          method: 'POST',
          body,
        },
      ),
    );
    return response.recoveryCodes;
  }

  async disable(password: string): Promise<void> {
    const body: TwoFactorPasswordRequest = {password};
    await this.send(() =>
      this.client.request<void>(Endpoints.users.twoFactor, {
        method: 'DELETE',
        body,
      }),
    );
  }

  private async send<T>(request: () => Promise<T>): Promise<T> {
    try {
      return await request();
    } catch (error) {
      throw mapError(error);
    }
  }
}

function mapError(error: unknown): unknown {
  if (!(error instanceof ApiError)) {
    return error;
  }
  const detail = (error.body as ProblemDetail | undefined)?.detail;
  if (error.status === 400 && detail === 'invalid_password') {
    return new WrongPasswordError();
  }
  if (error.status === 400 && detail === 'invalid_two_factor_code') {
    return new InvalidSetupCodeError();
  }
  if (error.status === 409) {
    return detail === 'two_factor_requires_password'
      ? new TwoFactorRequiresPasswordError()
      : new TwoFactorStateChangedError();
  }
  return error;
}
