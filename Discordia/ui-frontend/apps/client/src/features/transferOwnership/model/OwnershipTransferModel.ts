export type OwnershipTransferStatus = 'pending' | 'accepted' | 'rejected';

/**
 * Solicitud del propietario para ceder un servidor a otro miembro. La propiedad
 * no cambia hasta que el destinatario la acepta.
 */
export interface OwnershipTransfer {
  id: string;
  serverId: string;
  serverName: string;
  fromUsername: string;
  toUsername: string;
  status: OwnershipTransferStatus;
}
