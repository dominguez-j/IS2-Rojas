import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  IncomingCallsResponse,
  PrivateCallAccessResponse,
  PrivateCallResponse,
  StartPrivateCallRequest,
  VoiceParticipantsResponse,
  VoiceTokenResponse,
} from '@discordia/contracts';

import {
  PrivateCallBlockedError,
  PrivateCallBusyError,
  PrivateCallUnavailableError,
  VoiceAccessDeniedError,
  type PrivateCall,
  type PrivateCallAccess,
  type VoiceAccess,
  type VoiceParticipantsByChannel,
  type VoiceRepository,
} from '../model/VoiceModel';

function toPrivateCall(call: PrivateCallResponse): PrivateCall {
  return {
    callId: call.callId,
    conversationId: call.conversationId,
    caller: call.caller,
    callee: call.callee,
    status: call.status,
    video: call.video,
    createdAt: call.createdAt,
  };
}

function toPrivateCallAccess(
  response: PrivateCallAccessResponse,
): PrivateCallAccess {
  return {
    call: toPrivateCall(response.call),
    access: {url: response.url, token: response.token},
  };
}

export class HttpVoiceRepository implements VoiceRepository {
  constructor(private readonly apiClient: ApiClient) {}

  async join(serverId: string, channelId: string): Promise<VoiceAccess> {
    try {
      return await this.apiClient.request<VoiceTokenResponse>(
        Endpoints.voice.joinToken(serverId, channelId),
        {method: 'POST'},
      );
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        throw new VoiceAccessDeniedError();
      }
      throw error;
    }
  }

  async participants(serverId: string): Promise<VoiceParticipantsByChannel> {
    const response = await this.apiClient.request<VoiceParticipantsResponse>(
      Endpoints.voice.participants(serverId),
    );
    return Object.fromEntries(
      response.channels.map(channel => [
        channel.channelId,
        channel.participants.map(participant => ({
          username: participant.username,
          muted: participant.muted,
          deafened: participant.deafened ?? false,
          camera: participant.camera ?? false,
          screenSharing: participant.screenSharing ?? false,
        })),
      ]),
    );
  }

  /** 409 si el usuario ya tiene una llamada en curso; 404 si la conversación no permite llamar. */
  async startCall(
    conversationId: string,
    video: boolean,
  ): Promise<PrivateCallAccess> {
    const body: StartPrivateCallRequest = {conversationId, video};
    try {
      const response = await this.apiClient.request<PrivateCallAccessResponse>(
        Endpoints.voice.calls,
        {method: 'POST', body},
      );
      return toPrivateCallAccess(response);
    } catch (error) {
      if (error instanceof ApiError && error.status === 409)
        throw new PrivateCallBusyError();
      if (error instanceof ApiError && error.status === 403) {
        throw new PrivateCallBlockedError();
      }
      if (error instanceof ApiError && error.status === 404) {
        throw new PrivateCallUnavailableError();
      }
      throw error;
    }
  }

  async incomingCalls(): Promise<PrivateCall[]> {
    const response = await this.apiClient.request<IncomingCallsResponse>(
      Endpoints.voice.incomingCalls,
    );
    return response.items.map(toPrivateCall);
  }

  /** Sin llamada en curso el gateway responde 204 y `ApiClient` devuelve `undefined`. */
  async currentCall(): Promise<PrivateCall | null> {
    const response = await this.apiClient.request<
      PrivateCallResponse | undefined
    >(Endpoints.voice.currentCall);
    return response ? toPrivateCall(response) : null;
  }

  async getCall(callId: string): Promise<PrivateCall> {
    const response = await this.apiClient.request<PrivateCallResponse>(
      Endpoints.voice.call(callId),
    );
    return toPrivateCall(response);
  }

  /** Un 409 significa que la llamada ya no está sonando; se deja llegar como `ApiError`. */
  async acceptCall(callId: string): Promise<PrivateCallAccess> {
    const response = await this.apiClient.request<PrivateCallAccessResponse>(
      Endpoints.voice.acceptCall(callId),
      {method: 'POST'},
    );
    return toPrivateCallAccess(response);
  }

  async rejectCall(callId: string): Promise<PrivateCall> {
    const response = await this.apiClient.request<PrivateCallResponse>(
      Endpoints.voice.rejectCall(callId),
      {method: 'POST'},
    );
    return toPrivateCall(response);
  }

  async endCall(callId: string): Promise<PrivateCall> {
    const response = await this.apiClient.request<PrivateCallResponse>(
      Endpoints.voice.endCall(callId),
      {method: 'POST'},
    );
    return toPrivateCall(response);
  }
}
