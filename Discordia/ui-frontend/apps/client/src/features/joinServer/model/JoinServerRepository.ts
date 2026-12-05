/**
 * Error de dominio cuando el usuario está baneado del servidor al que intenta
 * unirse. El backend lanza `MemberBannedFromServerException` en
 * `JoinServerByInvitationService` y responde 403; como el mismo 403 significa
 * "no sos dueño" en otras operaciones, esta feature lo distingue por contexto.
 */
export class InvitationBannedError extends Error {
  constructor(
    message = 'Tu cuenta está baneada de este servidor, así que no podés unirte con la invitación.',
  ) {
    super(message);
    this.name = 'InvitationBannedError';
  }
}

export class InvitationUnavailableError extends Error {
  constructor() {
    super('Invitation does not exist, expired, or reached its usage limit');
    this.name = 'InvitationUnavailableError';
  }
}

export interface JoinServerRepository {
  /** Devuelve el id del servidor al que se unió el usuario. */
  joinServer(token: string): Promise<{serverId: string}>;
}
