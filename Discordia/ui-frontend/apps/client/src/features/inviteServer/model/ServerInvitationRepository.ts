import type {
  ActiveServerInvitation,
  InvitationOptions,
  ServerInvitation,
} from './ServerInvitation';

export class InvitationNotAllowedError extends Error {
  constructor() {
    super('Only server members can create invitations');
    this.name = 'InvitationNotAllowedError';
  }
}

export class InvitationServerNotFoundError extends Error {
  constructor() {
    super('Server not found');
    this.name = 'InvitationServerNotFoundError';
  }
}

export interface ServerInvitationRepository {
  createInvitation(
    serverId: string,
    options: InvitationOptions,
  ): Promise<ServerInvitation>;
  listActiveInvitations(serverId: string): Promise<ActiveServerInvitation[]>;
  revokeInvitation(serverId: string, invitationId: string): Promise<void>;
}
