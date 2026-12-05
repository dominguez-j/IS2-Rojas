import {act, renderHook, waitFor} from '@testing-library/react-native';

import {TransferTargetNotMemberError} from '../model/OwnershipTransferErrors';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';
import {useOwnershipTransferViewModel} from '../viewmodel/useOwnershipTransferViewModel';

const pending: OwnershipTransfer = {
  id: 't-1',
  serverId: 'dv',
  serverName: 'Devs Club',
  fromUsername: 'owner',
  toUsername: 'juan',
  status: 'pending',
};

function repositoryMock(
  overrides: Partial<jest.Mocked<OwnershipTransferRepository>> = {},
): jest.Mocked<OwnershipTransferRepository> {
  return {
    requestTransfer: jest.fn().mockResolvedValue(pending),
    getPendingTransfer: jest.fn().mockResolvedValue(null),
    listReceivedTransfers: jest.fn().mockResolvedValue([]),
    acceptTransfer: jest.fn(),
    rejectTransfer: jest.fn(),
    ...overrides,
  };
}

describe('useOwnershipTransferViewModel', () => {
  it('queda inactivo sin repository (el usuario no es el propietario)', async () => {
    const {result} = await renderHook(() =>
      useOwnershipTransferViewModel(null, 'dv'),
    );

    expect(result.current.canTransfer).toBe(false);
    expect(result.current.pendingTransfer).toBeNull();
  });

  it('carga la transferencia pendiente del servidor', async () => {
    const repository = repositoryMock({
      getPendingTransfer: jest.fn().mockResolvedValue(pending),
    });

    const {result} = await renderHook(() =>
      useOwnershipTransferViewModel(repository, 'dv'),
    );

    await waitFor(() =>
      expect(result.current.pendingTransfer).toEqual(pending),
    );
    expect(repository.getPendingTransfer).toHaveBeenCalledWith('dv');
  });

  it('confirma la transferencia al candidato elegido y la deja pendiente', async () => {
    const repository = repositoryMock();
    const {result} = await renderHook(() =>
      useOwnershipTransferViewModel(repository, 'dv'),
    );

    await act(async () => {
      result.current.startTransfer({username: 'juan', name: 'Juan'});
    });
    expect(result.current.candidate).toEqual({username: 'juan', name: 'Juan'});

    let requested: OwnershipTransfer | null = null;
    await act(async () => {
      requested = await result.current.confirmTransfer();
    });

    expect(repository.requestTransfer).toHaveBeenCalledWith('dv', 'juan');
    expect(requested).toEqual(pending);
    expect(result.current.pendingTransfer).toEqual(pending);
    expect(result.current.candidate).toBeNull();
  });

  it('muestra el error de dominio y conserva el candidato si falla', async () => {
    const repository = repositoryMock({
      requestTransfer: jest
        .fn()
        .mockRejectedValue(new TransferTargetNotMemberError()),
    });
    const {result} = await renderHook(() =>
      useOwnershipTransferViewModel(repository, 'dv'),
    );

    await act(async () => {
      result.current.startTransfer({username: 'extrano', name: 'Extraño'});
    });
    await act(async () => {
      await result.current.confirmTransfer();
    });

    expect(result.current.error).toBe(
      'Esa persona no es miembro del servidor.',
    );
    expect(result.current.candidate).toEqual({
      username: 'extrano',
      name: 'Extraño',
    });
    expect(result.current.pendingTransfer).toBeNull();
  });

  it('usa un mensaje genérico ante errores desconocidos', async () => {
    const repository = repositoryMock({
      requestTransfer: jest.fn().mockRejectedValue(new Error('network')),
    });
    const {result} = await renderHook(() =>
      useOwnershipTransferViewModel(repository, 'dv'),
    );

    await act(async () => {
      result.current.startTransfer({username: 'juan', name: 'Juan'});
    });
    await act(async () => {
      await result.current.confirmTransfer();
    });

    expect(result.current.error).toBe(
      'No se pudo iniciar la transferencia. Intentá nuevamente.',
    );
  });
});
