import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  CreateOwnershipTransferRequest,
  OwnershipTransferResponse,
} from '@discordia/contracts';

import {
  TransferAlreadyPendingError,
  TransferAlreadyRespondedError,
  TransferNotAllowedError,
  TransferTargetNotMemberError,
} from '../model/OwnershipTransferErrors';
import type {OwnershipTransfer} from '../model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../model/OwnershipTransferRepository';

type ErrorsByStatus = Partial<Record<number, Error>>;

function mapTransferError(error: unknown, byStatus: ErrorsByStatus): unknown {
  if (error instanceof ApiError) {
    return byStatus[error.status] ?? error;
  }
  return error;
}

function toOwnershipTransfer(
  response: OwnershipTransferResponse,
): OwnershipTransfer {
  return {
    id: response.transferId,
    serverId: response.serverId,
    serverName: response.serverName,
    fromUsername: response.fromUsername,
    toUsername: response.toUsername,
    status:
      response.status === 'ACCEPTED'
        ? 'accepted'
        : response.status === 'REJECTED'
          ? 'rejected'
          : 'pending',
  };
}

/** Transferencias de propiedad contra server-service (vía gateway). */
export class HttpOwnershipTransferRepository implements OwnershipTransferRepository {
  constructor(private readonly client: ApiClient) {}

  async requestTransfer(
    serverId: string,
    targetUsername: string,
  ): Promise<OwnershipTransfer> {
    const body: CreateOwnershipTransferRequest = {targetUsername};
    try {
      const transfer = await this.client.request<OwnershipTransferResponse>(
        Endpoints.servers.ownershipTransfers(serverId),
        {method: 'POST', body, auth: true},
      );
      return toOwnershipTransfer(transfer);
    } catch (error) {
      throw mapTransferError(error, {
        403: new TransferNotAllowedError(
          'Solo el propietario puede transferir el servidor.',
        ),
        409: new TransferAlreadyPendingError(),
        422: new TransferTargetNotMemberError(),
      });
    }
  }

  async getPendingTransfer(
    serverId: string,
  ): Promise<OwnershipTransfer | null> {
    const transfers = await this.client.request<OwnershipTransferResponse[]>(
      Endpoints.servers.ownershipTransfers(serverId),
      {auth: true},
    );
    const pending = transfers.find(transfer => transfer.status === 'PENDING');
    return pending ? toOwnershipTransfer(pending) : null;
  }

  async listReceivedTransfers(): Promise<OwnershipTransfer[]> {
    const transfers = await this.client.request<OwnershipTransferResponse[]>(
      Endpoints.servers.receivedOwnershipTransfers,
      {auth: true},
    );
    return transfers.map(toOwnershipTransfer);
  }

  acceptTransfer(transferId: string): Promise<OwnershipTransfer> {
    return this.respond(Endpoints.servers.acceptOwnershipTransfer(transferId), {
      422: new TransferTargetNotMemberError(
        'Ya no sos miembro de ese servidor.',
      ),
    });
  }

  rejectTransfer(transferId: string): Promise<OwnershipTransfer> {
    return this.respond(Endpoints.servers.rejectOwnershipTransfer(transferId));
  }

  private async respond(
    path: string,
    extra: ErrorsByStatus = {},
  ): Promise<OwnershipTransfer> {
    try {
      const transfer = await this.client.request<OwnershipTransferResponse>(
        path,
        {
          method: 'POST',
          auth: true,
        },
      );
      return toOwnershipTransfer(transfer);
    } catch (error) {
      throw mapTransferError(error, {
        403: new TransferNotAllowedError(
          'Solo el destinatario puede responder la transferencia.',
        ),
        404: new TransferAlreadyRespondedError(
          'La transferencia ya no existe.',
        ),
        409: new TransferAlreadyRespondedError(),
        ...extra,
      });
    }
  }
}
