import {act, renderHook, waitFor} from '@testing-library/react-native';
import {AppState, type AppStateStatus} from 'react-native';

import {
  PaymentProviderUnavailableError,
  PointsAlreadySpentError,
  PurchaseNotFoundError,
  type PendingCheckoutStore,
  type PointsRepository,
  type Purchase,
} from '../model/PointsModel';
import {usePointsViewModel} from '../viewmodel/usePointsViewModel';

const PACKAGES = [
  {id: 'points-550', points: 550, priceCents: 500000, currency: 'ARS'},
];
const PENDING: Purchase = {
  id: 'purchase-1',
  points: 550,
  status: 'pending',
  checkoutUrl: 'https://mercadopago.example/checkout',
};

let appState: AppStateStatus = 'active';
const appStateListeners = new Set<(state: AppStateStatus) => void>();

function moveAppTo(state: AppStateStatus) {
  appState = state;
  appStateListeners.forEach(listener => listener(state));
}

beforeEach(() => {
  appState = 'active';
  appStateListeners.clear();
  Object.defineProperty(AppState, 'currentState', {
    configurable: true,
    get: () => appState,
  });
  jest
    .spyOn(AppState, 'addEventListener')
    .mockImplementation((_type, listener) => {
      appStateListeners.add(listener);
      return {remove: () => appStateListeners.delete(listener)};
    });
});

afterEach(() => jest.restoreAllMocks());

function createRepository(): jest.Mocked<PointsRepository> {
  return {
    listPackages: jest.fn().mockResolvedValue(PACKAGES),
    getBalance: jest.fn().mockResolvedValue(0),
    listHistory: jest.fn().mockResolvedValue([]),
    createPurchase: jest.fn().mockResolvedValue(PENDING),
    getPurchase: jest.fn().mockResolvedValue(PENDING),
    requestRefund: jest
      .fn()
      .mockResolvedValue({...PENDING, status: 'refunded'}),
  };
}

function createPendingCheckout(
  initial: string | null = null,
): PendingCheckoutStore {
  let purchaseId = initial;
  return {
    remember: id => {
      purchaseId = id;
    },
    recall: () => purchaseId,
    forget: () => {
      purchaseId = null;
    },
  };
}

async function setup(
  repository: PointsRepository,
  options: {
    returnedPurchaseId?: string;
    maxPolls?: number;
    pendingCheckout?: PendingCheckoutStore;
  } = {},
) {
  const pendingCheckout = options.pendingCheckout ?? createPendingCheckout();
  const openCheckout = jest.fn().mockResolvedValue(undefined);
  let keys = 0;
  const hook = await renderHook(() =>
    usePointsViewModel({
      repository,
      openCheckout,
      createIdempotencyKey: () => `key-${++keys}`,
      pendingCheckout,
      pollIntervalMs: 1,
      maxPolls: options.maxPolls ?? 50,
      returnedPurchaseId: options.returnedPurchaseId,
    }),
  );
  await waitFor(() => expect(hook.result.current.phase).toBe('ready'));
  return {...hook, openCheckout, pendingCheckout};
}

describe('usePointsViewModel', () => {
  it('carga paquetes, saldo e historial', async () => {
    const repository = createRepository();
    repository.getBalance.mockResolvedValue(650);

    const {result} = await setup(repository);

    expect(result.current.packages).toEqual(PACKAGES);
    expect(result.current.balance).toBe(650);
  });

  it('compra: abre el checkout y acredita cuando el backend confirma el pago', async () => {
    const repository = createRepository();
    const {result, openCheckout} = await setup(repository);
    repository.getPurchase
      .mockResolvedValueOnce(PENDING)
      .mockResolvedValue({...PENDING, status: 'approved'});
    repository.getBalance.mockResolvedValue(550);

    await act(async () => result.current.buy('points-550'));

    expect(repository.createPurchase).toHaveBeenCalledWith(
      'points-550',
      'key-1',
    );
    expect(openCheckout).toHaveBeenCalledWith(
      'https://mercadopago.example/checkout',
    );
    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'approved', points: 550}),
    );
    expect(result.current.awaitingConfirmation).toBe(false);
    await waitFor(() => expect(result.current.balance).toBe(550));
  });

  it('avisa si después de la compra no se puede actualizar el saldo', async () => {
    const repository = createRepository();
    const {result} = await setup(repository);
    repository.getPurchase.mockResolvedValue({...PENDING, status: 'approved'});
    repository.getBalance.mockRejectedValue(new Error('sin red'));

    await act(async () => result.current.buy('points-550'));

    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'approved', points: 550}),
    );
    await waitFor(() =>
      expect(result.current.submitError).toMatch(
        /no pudimos actualizar tu saldo/,
      ),
    );
  });

  it('un pago rechazado se informa sin cambiar el saldo', async () => {
    const repository = createRepository();
    repository.getPurchase.mockResolvedValue({...PENDING, status: 'rejected'});

    const {result} = await setup(repository, {
      returnedPurchaseId: 'purchase-1',
    });

    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'rejected', points: 550}),
    );
    await waitFor(() => expect(repository.getBalance).toHaveBeenCalledTimes(2));
    expect(result.current.balance).toBe(0);
  });

  it('si la compra no se confirma a tiempo deja de esperar y lo informa', async () => {
    const repository = createRepository();
    const pendingCheckout = createPendingCheckout('purchase-1');

    const {result} = await setup(repository, {
      returnedPurchaseId: 'purchase-1',
      maxPolls: 3,
      pendingCheckout,
    });

    expect(repository.getPurchase).toHaveBeenCalledWith('purchase-1');
    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'unconfirmed'}),
    );
    expect(result.current.awaitingConfirmation).toBe(false);
    expect(repository.getPurchase).toHaveBeenCalledTimes(3);
    expect(pendingCheckout.recall()).toBeNull();
  });

  it('recuerda la compra mientras se paga y la olvida cuando se resuelve', async () => {
    const repository = createRepository();
    const {result, openCheckout, pendingCheckout} = await setup(repository);
    let rememberedAtCheckout: string | null = null;
    openCheckout.mockImplementation(async () => {
      rememberedAtCheckout = pendingCheckout.recall();
      repository.getPurchase.mockResolvedValue({
        ...PENDING,
        status: 'rejected',
      });
    });

    await act(async () => result.current.buy('points-550'));

    expect(rememberedAtCheckout).toBe('purchase-1');
    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'rejected', points: 550}),
    );
    expect(pendingCheckout.recall()).toBeNull();
  });

  it('no empieza a esperar hasta que se cierra el checkout', async () => {
    const repository = createRepository();
    const {result, openCheckout} = await setup(repository);
    let closeCheckout: () => void = () => undefined;
    openCheckout.mockImplementation(
      () => new Promise<void>(resolve => (closeCheckout = resolve)),
    );

    let buying: Promise<void> = Promise.resolve();
    await act(async () => {
      buying = result.current.buy('points-550');
    });
    await waitFor(() => expect(openCheckout).toHaveBeenCalled());

    expect(result.current.awaitingConfirmation).toBe(false);
    expect(repository.getPurchase).not.toHaveBeenCalled();

    await act(async () => {
      closeCheckout();
      await buying;
    });

    await waitFor(() =>
      expect(repository.getPurchase).toHaveBeenCalledWith('purchase-1'),
    );
  });

  it('en Android la espera se pausa mientras se paga y arranca al volver a la app', async () => {
    const repository = createRepository();
    const {result, openCheckout} = await setup(repository, {maxPolls: 2});
    // En Android `openCheckout` resuelve apenas se abre el navegador, con la app ya de fondo.
    openCheckout.mockImplementation(async () => moveAppTo('background'));

    await act(async () => result.current.buy('points-550'));
    await new Promise(resolve => setTimeout(resolve, 20));

    expect(repository.getPurchase).not.toHaveBeenCalled();
    expect(result.current.outcome).toBeNull();
    expect(result.current.awaitingConfirmation).toBe(true);

    repository.getPurchase.mockResolvedValue({...PENDING, status: 'rejected'});
    await act(async () => moveAppTo('active'));

    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'rejected', points: 550}),
    );
  });

  it('sin external_reference retoma la compra recordada e informa el rechazo', async () => {
    const repository = createRepository();
    repository.getPurchase.mockResolvedValue({...PENDING, status: 'rejected'});
    const pendingCheckout = createPendingCheckout('purchase-1');

    const {result} = await setup(repository, {pendingCheckout});

    expect(repository.getPurchase).toHaveBeenCalledWith('purchase-1');
    await waitFor(() =>
      expect(result.current.outcome).toEqual({status: 'rejected', points: 550}),
    );
    expect(pendingCheckout.recall()).toBeNull();
  });

  it('descarta una compra recordada que el backend no reconoce', async () => {
    const repository = createRepository();
    repository.getPurchase.mockRejectedValue(new PurchaseNotFoundError());
    const pendingCheckout = createPendingCheckout('purchase-de-otra-sesion');

    const {result} = await setup(repository, {pendingCheckout});

    await waitFor(() =>
      expect(result.current.awaitingConfirmation).toBe(false),
    );
    expect(repository.getPurchase).toHaveBeenCalledTimes(1);
    expect(result.current.outcome).toBeNull();
    expect(pendingCheckout.recall()).toBeNull();
  });

  it('reintentar tras un error usa la misma clave de idempotencia', async () => {
    const repository = createRepository();
    repository.createPurchase
      .mockRejectedValueOnce(new PaymentProviderUnavailableError())
      .mockResolvedValue(PENDING);
    const {result} = await setup(repository);

    await act(async () => result.current.buy('points-550'));
    expect(result.current.submitError).toContain('Mercado Pago');
    await act(async () => result.current.buy('points-550'));

    expect(repository.createPurchase.mock.calls).toEqual([
      ['points-550', 'key-1'],
      ['points-550', 'key-1'],
    ]);
  });

  it('una compra nueva después de una exitosa usa otra clave', async () => {
    const repository = createRepository();
    repository.getPurchase.mockResolvedValue({...PENDING, status: 'approved'});
    const {result} = await setup(repository);

    await act(async () => result.current.buy('points-550'));
    await waitFor(() =>
      expect(result.current.awaitingConfirmation).toBe(false),
    );
    await act(async () => result.current.buy('points-550'));
    await waitFor(() => expect(repository.getBalance).toHaveBeenCalledTimes(3));

    expect(repository.createPurchase.mock.calls.map(call => call[1])).toEqual([
      'key-1',
      'key-2',
    ]);
  });

  it('si falla la carga ofrece reintentar', async () => {
    const repository = createRepository();
    repository.listPackages.mockRejectedValueOnce(new Error('red'));
    const hook = await renderHook(() =>
      usePointsViewModel({
        repository,
        openCheckout: jest.fn(),
        createIdempotencyKey: () => 'k',
        pendingCheckout: createPendingCheckout(),
      }),
    );
    await waitFor(() => expect(hook.result.current.phase).toBe('load-error'));

    await act(async () => hook.result.current.reload());

    await waitFor(() => expect(hook.result.current.phase).toBe('ready'));
  });

  describe('reembolso', () => {
    const REFUND_PENDING: Purchase = {...PENDING, status: 'refund_pending'};

    it('un reembolso aprobado se informa y recarga el saldo', async () => {
      const repository = createRepository();
      repository.getBalance.mockResolvedValue(550);
      const {result} = await setup(repository);
      repository.getBalance.mockResolvedValue(0);

      await act(async () => result.current.requestRefund('purchase-1'));

      expect(repository.requestRefund).toHaveBeenCalledWith('purchase-1');
      expect(result.current.outcome).toEqual({status: 'refunded', points: 550});
      expect(result.current.awaitingRefund).toBe(false);
      await waitFor(() => expect(result.current.balance).toBe(0));
    });

    it('un reembolso en proceso se espera hasta que Mercado Pago lo confirma', async () => {
      const repository = createRepository();
      repository.requestRefund.mockResolvedValue(REFUND_PENDING);
      repository.getPurchase
        .mockResolvedValueOnce(REFUND_PENDING)
        .mockResolvedValue({...PENDING, status: 'refunded'});
      const {result} = await setup(repository);

      await act(async () => result.current.requestRefund('purchase-1'));

      await waitFor(() =>
        expect(result.current.outcome).toEqual({
          status: 'refunded',
          points: 550,
        }),
      );
      expect(result.current.awaitingRefund).toBe(false);
    });

    it('un reembolso rechazado avisa que los puntos volvieron', async () => {
      const repository = createRepository();
      repository.requestRefund.mockResolvedValue(REFUND_PENDING);
      repository.getPurchase.mockResolvedValue({
        ...PENDING,
        status: 'approved',
      });
      const {result} = await setup(repository);

      await act(async () => result.current.requestRefund('purchase-1'));

      await waitFor(() =>
        expect(result.current.outcome).toEqual({status: 'refund-rejected'}),
      );
    });

    it('si el reembolso no se confirma a tiempo avisa que sigue en proceso', async () => {
      const repository = createRepository();
      repository.requestRefund.mockResolvedValue(REFUND_PENDING);
      repository.getPurchase.mockResolvedValue(REFUND_PENDING);
      const {result} = await setup(repository, {maxPolls: 3});

      await act(async () => result.current.requestRefund('purchase-1'));

      await waitFor(() =>
        expect(result.current.outcome).toEqual({status: 'refund-in-process'}),
      );
      expect(repository.getPurchase).toHaveBeenCalledTimes(3);
      expect(result.current.awaitingRefund).toBe(false);
    });

    it('si ya gastó los puntos muestra el motivo', async () => {
      const repository = createRepository();
      repository.requestRefund.mockRejectedValue(new PointsAlreadySpentError());
      const {result} = await setup(repository);

      await act(async () => result.current.requestRefund('purchase-1'));

      expect(result.current.submitError).toBe(
        'Ya usaste los puntos de esta compra, así que no se puede reembolsar.',
      );
      expect(result.current.outcome).toBeNull();
      expect(result.current.refundingPurchaseId).toBeNull();
    });
  });
});
