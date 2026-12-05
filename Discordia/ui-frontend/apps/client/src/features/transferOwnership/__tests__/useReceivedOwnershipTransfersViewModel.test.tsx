import {act, renderHook, waitFor} from '@testing-library/react-native';
import {AppState} from 'react-native';
import type {AppStateStatus} from 'react-native';

import {TransferAlreadyRespondedError} from '../model/OwnershipTransferErrors';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';
import {useReceivedOwnershipTransfersViewModel} from '../viewmodel/useReceivedOwnershipTransfersViewModel';

function transfer(id: string, serverName: string): OwnershipTransfer {
  return {
    id,
    serverId: `server-${id}`,
    serverName,
    fromUsername: 'owner',
    toUsername: 'juan',
    status: 'pending',
  };
}

const devsClub = transfer('t-1', 'Devs Club');
const gamers = transfer('t-2', 'Gamers');

function repositoryMock(
  received: OwnershipTransfer[] = [devsClub],
): jest.Mocked<OwnershipTransferRepository> {
  return {
    requestTransfer: jest.fn(),
    getPendingTransfer: jest.fn(),
    listReceivedTransfers: jest.fn().mockResolvedValue(received),
    acceptTransfer: jest.fn().mockImplementation(async (id: string) => ({
      ...[devsClub, gamers].find(t => t.id === id)!,
      status: 'accepted',
    })),
    rejectTransfer: jest.fn().mockImplementation(async (id: string) => ({
      ...[devsClub, gamers].find(t => t.id === id)!,
      status: 'rejected',
    })),
  };
}

let appStateListener: ((state: AppStateStatus) => void) | null = null;

beforeEach(() => {
  appStateListener = null;
  jest
    .spyOn(AppState, 'addEventListener')
    .mockImplementation((_event, listener) => {
      appStateListener = listener as (state: AppStateStatus) => void;
      return {remove: jest.fn()};
    });
});

afterEach(() => {
  jest.restoreAllMocks();
});

describe('useReceivedOwnershipTransfersViewModel', () => {
  it('no consulta nada sin repository', async () => {
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(null),
    );

    expect(result.current.current).toBeNull();
    expect(AppState.addEventListener).not.toHaveBeenCalled();
  });

  it('consulta las recibidas al montar y muestra la primera', async () => {
    const repository = repositoryMock([devsClub, gamers]);

    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository),
    );

    await waitFor(() => expect(result.current.current).toEqual(devsClub));
  });

  it('vuelve a consultar cuando la app vuelve al primer plano', async () => {
    const repository = repositoryMock([]);
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository),
    );
    await waitFor(() =>
      expect(repository.listReceivedTransfers).toHaveBeenCalledTimes(1),
    );

    repository.listReceivedTransfers.mockResolvedValue([devsClub]);
    await act(async () => {
      appStateListener?.('background');
    });
    expect(repository.listReceivedTransfers).toHaveBeenCalledTimes(1);

    await act(async () => {
      appStateListener?.('active');
    });

    await waitFor(() => expect(result.current.current).toEqual(devsClub));
    expect(repository.listReceivedTransfers).toHaveBeenCalledTimes(2);
  });

  it('acepta la solicitud, la quita y avisa con onAccepted', async () => {
    const repository = repositoryMock([devsClub, gamers]);
    const onAccepted = jest.fn();
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository, {onAccepted}),
    );
    await waitFor(() => expect(result.current.current).toEqual(devsClub));

    await act(async () => {
      await result.current.accept();
    });

    expect(repository.acceptTransfer).toHaveBeenCalledWith('t-1');
    expect(onAccepted).toHaveBeenCalledWith({...devsClub, status: 'accepted'});
    expect(result.current.current).toEqual(gamers);
  });

  it('rechaza la solicitud y avisa con onRejected', async () => {
    const repository = repositoryMock();
    const onRejected = jest.fn();
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository, {onRejected}),
    );
    await waitFor(() => expect(result.current.current).toEqual(devsClub));

    await act(async () => {
      await result.current.reject();
    });

    expect(repository.rejectTransfer).toHaveBeenCalledWith('t-1');
    expect(onRejected).toHaveBeenCalledWith({...devsClub, status: 'rejected'});
    expect(result.current.current).toBeNull();
  });

  it('descarta la solicitud si ya fue respondida y muestra el motivo', async () => {
    const repository = repositoryMock();
    repository.acceptTransfer.mockRejectedValue(
      new TransferAlreadyRespondedError(),
    );
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository),
    );
    await waitFor(() => expect(result.current.current).toEqual(devsClub));

    await act(async () => {
      await result.current.accept();
    });

    expect(result.current.error).toBe('Esta transferencia ya fue respondida.');
    expect(result.current.current).toBeNull();
  });

  it('conserva la solicitud ante un error genérico para reintentar', async () => {
    const repository = repositoryMock();
    repository.acceptTransfer.mockRejectedValue(new Error('network'));
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository),
    );
    await waitFor(() => expect(result.current.current).toEqual(devsClub));

    await act(async () => {
      await result.current.accept();
    });

    expect(result.current.error).toBe(
      'No se pudo responder la transferencia. Intentá nuevamente.',
    );
    expect(result.current.current).toEqual(devsClub);
  });

  it('"decidir después" la oculta hasta la próxima consulta', async () => {
    const repository = repositoryMock();
    const {result} = await renderHook(() =>
      useReceivedOwnershipTransfersViewModel(repository),
    );
    await waitFor(() => expect(result.current.current).toEqual(devsClub));

    await act(async () => {
      result.current.postpone();
    });
    expect(result.current.current).toBeNull();
    expect(repository.acceptTransfer).not.toHaveBeenCalled();
    expect(repository.rejectTransfer).not.toHaveBeenCalled();

    await act(async () => {
      appStateListener?.('active');
    });
    await waitFor(() => expect(result.current.current).toEqual(devsClub));
  });
});
