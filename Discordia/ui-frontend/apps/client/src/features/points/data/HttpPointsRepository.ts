import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  isProblemType,
  POINTS_ALREADY_SPENT_TYPE,
  REFUND_WINDOW_EXPIRED_TYPE,
  type CheckoutReturn,
  type CreatePurchaseRequest,
  type PointPackageListResponse,
  type PointsBalanceResponse,
  type PointsHistoryResponse,
  type PurchaseResponse,
} from '@discordia/contracts';

import {
  PackageUnavailableError,
  PaymentProviderUnavailableError,
  PointsAlreadySpentError,
  PurchaseNotFoundError,
  RefundWindowExpiredError,
  type PointPackage,
  type PointsMovement,
  type PointsRepository,
  type Purchase,
} from '../model/PointsModel';

/** Catálogo, saldo y compras de puntos de payments-service, a través del gateway. */
export class HttpPointsRepository implements PointsRepository {
  private readonly client: ApiClient;
  private readonly returnTo: CheckoutReturn;

  /** `returnTo`: adónde vuelve el checkout. La app pide volver a la app, no al navegador. */
  constructor(client: ApiClient, returnTo: CheckoutReturn = 'web') {
    this.client = client;
    this.returnTo = returnTo;
  }

  async listPackages(): Promise<PointPackage[]> {
    const response = await this.client.request<PointPackageListResponse>(
      Endpoints.points.packages,
    );
    return response.items;
  }

  async getBalance(): Promise<number> {
    const response = await this.client.request<PointsBalanceResponse>(
      Endpoints.points.balance,
    );
    return response.balance;
  }

  async listHistory(): Promise<PointsMovement[]> {
    const response = await this.client.request<PointsHistoryResponse>(
      Endpoints.points.history,
    );
    return response.items.map(
      ({id, points, reason, createdAt, purchaseId, refundableUntil}) => ({
        id,
        points,
        reason,
        createdAt,
        purchaseId,
        refundableUntil,
      }),
    );
  }

  async createPurchase(
    packageId: string,
    idempotencyKey: string,
  ): Promise<Purchase> {
    // La web no manda `returnTo`: el backend vuelve a la web por defecto.
    const body: CreatePurchaseRequest =
      this.returnTo === 'app' ? {packageId, returnTo: 'app'} : {packageId};
    try {
      return toPurchase(
        await this.client.request<PurchaseResponse>(
          Endpoints.points.purchases,
          {
            method: 'POST',
            body,
            headers: {'Idempotency-Key': idempotencyKey},
          },
        ),
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 502) {
        throw new PaymentProviderUnavailableError();
      }
      if (error instanceof ApiError && error.status === 404) {
        throw new PackageUnavailableError();
      }
      throw error;
    }
  }

  async getPurchase(purchaseId: string): Promise<Purchase> {
    try {
      return toPurchase(
        await this.client.request<PurchaseResponse>(
          Endpoints.points.purchase(purchaseId),
        ),
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) {
        throw new PurchaseNotFoundError();
      }
      throw error;
    }
  }

  async requestRefund(purchaseId: string): Promise<Purchase> {
    try {
      return toPurchase(
        await this.client.request<PurchaseResponse>(
          Endpoints.points.refund(purchaseId),
          {
            method: 'POST',
          },
        ),
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) {
        throw new PurchaseNotFoundError();
      }
      if (
        error instanceof ApiError &&
        isProblemType(error.body, POINTS_ALREADY_SPENT_TYPE)
      ) {
        throw new PointsAlreadySpentError();
      }
      if (
        error instanceof ApiError &&
        isProblemType(error.body, REFUND_WINDOW_EXPIRED_TYPE)
      ) {
        throw new RefundWindowExpiredError();
      }
      throw error;
    }
  }
}

function toPurchase({
  id,
  points,
  status,
  checkoutUrl,
}: PurchaseResponse): Purchase {
  return {id, points, status, checkoutUrl};
}
