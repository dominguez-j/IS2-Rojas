import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';
import type {
  ActiveServerInvitationResponse,
  CreateServerInvitationRequest,
  ServerInvitationResponse,
} from '@discordia/contracts';

import type {
  ActiveServerInvitation,
  InvitationOptions,
  ServerInvitation,
} from '../model/ServerInvitation';
import {
  InvitationNotAllowedError,
  InvitationServerNotFoundError,
  type ServerInvitationRepository,
} from '../model/ServerInvitationRepository';

export class HttpServerInvitationRepository implements ServerInvitationRepository {
  constructor(private readonly client: ApiClient) {}

  async createInvitation(
    serverId: string,
    options: InvitationOptions,
  ): Promise<ServerInvitation> {
    const body: CreateServerInvitationRequest = {
      maxAgeSeconds: options.maxAgeSeconds,
      maxUses: options.maxUses,
    };
    try {
      const response = await this.client.request<ServerInvitationResponse>(
        Endpoints.servers.createInvitation(serverId),
        {method: 'POST', body, auth: true},
      );
      return {
        token: response.token,
        expiresAt: response.expiresAt,
        maxUses: response.maxUses,
      };
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new InvitationNotAllowedError();
      }
      if (error instanceof ApiError && error.status === 404) {
        throw new InvitationServerNotFoundError();
      }
      throw error;
    }
  }

  async listActiveInvitations(
    serverId: string,
  ): Promise<ActiveServerInvitation[]> {
    const invitations = await this.client.request<
      ActiveServerInvitationResponse[]
    >(Endpoints.servers.invitations(serverId), {auth: true});

    return invitations.map(
      ({invitationId, createdBy, createdAt, expiresAt, maxUses, useCount}) => ({
        invitationId,
        createdBy,
        createdAt,
        expiresAt,
        maxUses,
        useCount,
      }),
    );
  }

  revokeInvitation(serverId: string, invitationId: string): Promise<void> {
    return this.client.request<void>(
      Endpoints.servers.invitation(serverId, invitationId),
      {method: 'DELETE', auth: true},
    );
  }
}
