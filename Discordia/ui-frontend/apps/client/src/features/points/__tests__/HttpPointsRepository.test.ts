import {ApiClient} from '@discordia/api-client';

import {HttpPointsRepository} from '../data/HttpPointsRepository';
import {
  PackageUnavailableError,
  PaymentProviderUnavailableError,
  PointsAlreadySpentError,
  PurchaseNotFoundError,
  RefundWindowExpiredError,
} from '../model/PointsModel';

function response(status: number, body?: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => (body === undefined ? '' : JSON.stringify(body)),
  };
}

function setup(status: number, body?: unknown, returnTo?: 'web' | 'app') {
  const fetchFn = jest.fn().mockResolvedValue(response(status, body));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  return {repository: new HttpPointsRepository(client, returnTo), fetchFn};
}

const PURCHASE = {
  id: 'purchase-1',
  packageId: 'points-550',
  points: 550,
  priceCents: 500000,
  currency: 'ARS',
  status: 'pending',
  checkoutUrl: 'https://mercadopago.example/checkout',
  createdAt: '2026-10-30T12:00:00Z',
};

describe('HttpPointsRepository', () => {
  it('lista los paquetes', async () => {
    const pack = {
      id: 'points-100',
      points: 100,
      priceCents: 100000,
      currency: 'ARS',
    };
    const {repository, fetchFn} = setup(200, {items: [pack]});

    await expect(repository.listPackages()).resolves.toEqual([pack]);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/points/packages',
      expect.objectContaining({method: 'GET'}),
    );
  });

  it('consulta el saldo y el historial', async () => {
    const {repository: balanceRepository} = setup(200, {balance: 650});
    await expect(balanceRepository.getBalance()).resolves.toBe(650);

    const movement = {
      id: 'm-1',
      points: 550,
      reason: 'purchase',
      packageId: 'points-550',
      createdAt: '2026-10-30T12:00:00Z',
      purchaseId: 'purchase-1',
      refundableUntil: '2026-11-06T12:00:00Z',
    };
    const {repository, fetchFn} = setup(200, {items: [movement]});
    await expect(repository.listHistory()).resolves.toEqual([
      {
        id: 'm-1',
        points: 550,
        reason: 'purchase',
        createdAt: '2026-10-30T12:00:00Z',
        purchaseId: 'purchase-1',
        refundableUntil: '2026-11-06T12:00:00Z',
      },
    ]);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/points/history',
      expect.anything(),
    );
  });

  it('crea la compra con la clave de idempotencia y solo el paquete', async () => {
    const {repository, fetchFn} = setup(201, PURCHASE);

    await expect(
      repository.createPurchase('points-550', 'key-1'),
    ).resolves.toEqual({
      id: 'purchase-1',
      points: 550,
      status: 'pending',
      checkoutUrl: 'https://mercadopago.example/checkout',
    });
    const [url, init] = fetchFn.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('https://gateway.example/api/v1/points/purchases');
    expect(init.method).toBe('POST');
    expect(JSON.parse(String(init.body))).toEqual({packageId: 'points-550'});
    expect(init.headers).toEqual(
      expect.objectContaining({'Idempotency-Key': 'key-1'}),
    );
  });

  it('traduce el proveedor caído y el paquete inexistente', async () => {
    await expect(
      setup(502).repository.createPurchase('points-550', 'k'),
    ).rejects.toBeInstanceOf(PaymentProviderUnavailableError);
    await expect(
      setup(404).repository.createPurchase('points-9', 'k'),
    ).rejects.toBeInstanceOf(PackageUnavailableError);
  });

  it('consulta el estado de una compra', async () => {
    const {repository, fetchFn} = setup(200, {...PURCHASE, status: 'approved'});

    await expect(repository.getPurchase('purchase-1')).resolves.toMatchObject({
      status: 'approved',
    });
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/points/purchases/purchase-1',
      expect.anything(),
    );
  });

  it('traduce la compra inexistente', async () => {
    await expect(
      setup(404).repository.getPurchase('purchase-9'),
    ).rejects.toBeInstanceOf(PurchaseNotFoundError);
  });

  it('pide el reembolso de una compra', async () => {
    const {repository, fetchFn} = setup(200, {...PURCHASE, status: 'refunded'});

    await expect(repository.requestRefund('purchase-1')).resolves.toMatchObject(
      {
        status: 'refunded',
      },
    );
    const [url, init] = fetchFn.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(
      'https://gateway.example/api/v1/points/purchases/purchase-1/refund',
    );
    expect(init.method).toBe('POST');
  });

  it('traduce los motivos por los que no se puede reembolsar', async () => {
    const problem = (code: string) => ({
      type: `https://discordia.local/problems/${code}`,
      status: 409,
    });

    await expect(
      setup(409, problem('points_already_spent')).repository.requestRefund(
        'purchase-1',
      ),
    ).rejects.toBeInstanceOf(PointsAlreadySpentError);
    await expect(
      setup(409, problem('refund_window_expired')).repository.requestRefund(
        'purchase-1',
      ),
    ).rejects.toBeInstanceOf(RefundWindowExpiredError);
    await expect(
      setup(404).repository.requestRefund('purchase-9'),
    ).rejects.toBeInstanceOf(PurchaseNotFoundError);
  });
});

test('desde la app pide volver a la app al terminar el checkout', async () => {
  const {repository, fetchFn} = setup(
    201,
    {
      id: 'purchase-1',
      points: 550,
      status: 'pending',
      checkoutUrl: 'https://mercadopago.example/checkout',
    },
    'app',
  );

  await repository.createPurchase('points-550', 'key-1');

  const [, init] = fetchFn.mock.calls[0] as [string, RequestInit];
  expect(JSON.parse(String(init.body))).toEqual({
    packageId: 'points-550',
    returnTo: 'app',
  });
});
