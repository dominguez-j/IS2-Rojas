import type {OwnershipTransfer} from './OwnershipTransferModel';

export interface OwnershipTransferRepository {
  requestTransfer(
    serverId: string,
    targetUsername: string,
  ): Promise<OwnershipTransfer>;
  /** La transferencia pendiente del servidor, o `null` si no hay. Solo para el propietario. */
  getPendingTransfer(serverId: string): Promise<OwnershipTransfer | null>;
  /** Las transferencias pendientes en las que el usuario actual es el destinatario. */
  listReceivedTransfers(): Promise<OwnershipTransfer[]>;
  acceptTransfer(transferId: string): Promise<OwnershipTransfer>;
  rejectTransfer(transferId: string): Promise<OwnershipTransfer>;
}
