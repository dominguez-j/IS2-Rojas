/** Respuesta de `POST /voice/servers/{serverId}/channels/{channelId}/token` (voice-service). */
export type VoiceTokenResponse = {
  url: string;
  token: string;
};

/** Respuesta de `GET /voice/servers/{serverId}/participants` (voice-service). */
export type VoiceParticipantsResponse = {
  channels: {
    channelId: string;
    participants: {
      username: string;
      muted: boolean;
      /** Los tres siguientes se agregaron después: un voice-service anterior no los manda. */
      deafened?: boolean;
      camera?: boolean;
      screenSharing?: boolean;
    }[];
  }[];
};

/** Estados de una llamada privada 1:1 (`CallResponse.status` del voice-service). */
export type PrivateCallStatus =
  'RINGING' | 'ACTIVE' | 'REJECTED' | 'MISSED' | 'ENDED';

/** Llamada privada 1:1 entre dos usuarios de una conversación directa (voice-service). */
export type PrivateCallResponse = {
  callId: string;
  conversationId: string;
  caller: string;
  callee: string;
  status: PrivateCallStatus;
  video: boolean;
  createdAt: string;
};

/** Respuesta de `POST /voice/calls` y de `POST /voice/calls/{callId}/accept` (voice-service). */
export type PrivateCallAccessResponse = {
  call: PrivateCallResponse;
  url: string;
  token: string;
};

/** Respuesta de `GET /voice/calls/incoming` (voice-service). */
export type IncomingCallsResponse = {
  items: PrivateCallResponse[];
};

/** Cuerpo de `POST /voice/calls` (voice-service). */
export type StartPrivateCallRequest = {
  conversationId: string;
  video: boolean;
};
