import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';
import type {ServerMemberResponse} from '@discordia/contracts';

import {
  InvitationBannedError,
  InvitationUnavailableError,
  type JoinServerRepository,
} from '../model/JoinServerRepository';

export class HttpJoinServerRepository implements JoinServerRepository {
  constructor(private readonly client: ApiClient) {}

  async joinServer(token: string): Promise<{serverId: string}> {
    try {
      const response = await this.client.request<ServerMemberResponse>(
        Endpoints.servers.joinByInvitation(token),
        {method: 'POST', auth: true},
      );
      return {serverId: response.serverId};
    } catch (error) {
      if (error instanceof ApiError) {
        // 403: hay un ban vigente; el token de invitación no lo habilita a volver.
        if (error.status === 403) {
          throw new InvitationBannedError();
        }
        // 404: no existe, venció o se usó todas las veces. 422: token mal formado.
        if (error.status === 404 || error.status === 422) {
          throw new InvitationUnavailableError();
        }
      }
      throw error;
    }
  }
}
