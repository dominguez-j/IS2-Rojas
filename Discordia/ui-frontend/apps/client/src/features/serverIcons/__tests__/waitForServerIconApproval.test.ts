import type {ServerIconRepository} from '../model/ServerIconRepository';
import {waitForServerIconApproval} from '../model/waitForServerIconApproval';

function repositoryWith(...statuses: string[]): ServerIconRepository {
  const getUploadState = jest.fn();
  for (const status of statuses) {
    getUploadState.mockResolvedValueOnce({
      status,
      current: status === 'APPROVED',
      rejectionReason: 'X',
    });
  }
  return {getUploadState} as unknown as ServerIconRepository;
}

describe('waitForServerIconApproval', () => {
  const sleep = jest.fn(async () => undefined);

  it('espera mientras está pendiente y termina al aprobarse', async () => {
    const repository = repositoryWith('PENDING', 'PENDING', 'APPROVED');

    await expect(
      waitForServerIconApproval(repository, 's', 'u', {sleep, now: () => 0}),
    ).resolves.toEqual({status: 'approved'});
    expect(sleep).toHaveBeenCalledTimes(2);
  });

  it('devuelve el motivo del rechazo y trata los demás finales como no aplicados', async () => {
    await expect(
      waitForServerIconApproval(repositoryWith('REJECTED'), 's', 'u', {sleep}),
    ).resolves.toEqual({status: 'rejected', reason: 'X'});
    await expect(
      waitForServerIconApproval(repositoryWith('DISCARDED'), 's', 'u', {sleep}),
    ).resolves.toEqual({status: 'rejected', reason: null});
  });

  it('se rinde al pasar el límite y deja la validación pendiente', async () => {
    let clock = 0;
    const repository = repositoryWith('PENDING', 'PENDING', 'PENDING');

    const outcome = await waitForServerIconApproval(repository, 's', 'u', {
      intervalMs: 1000,
      timeoutMs: 1500,
      now: () => clock,
      sleep: async ms => {
        clock += ms;
      },
    });

    expect(outcome).toEqual({status: 'pending'});
  });
});
