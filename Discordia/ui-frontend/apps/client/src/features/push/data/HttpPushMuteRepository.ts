import {Endpoints, type ApiClient} from '@discordia/api-client';

import type {
  PushMuteRepository,
  PushMuteStatus,
  PushMuteTarget,
} from '../model/PushMute';

export class HttpPushMuteRepository implements PushMuteRepository {
  constructor(private readonly api: ApiClient) {}

  get(target: PushMuteTarget, signal?: AbortSignal): Promise<PushMuteStatus> {
    return this.api.request(
      Endpoints.notifications.mute(target.scope, target.id),
      {signal},
    );
  }

  mute(target: PushMuteTarget, duration: string): Promise<PushMuteStatus> {
    return this.api.request(
      Endpoints.notifications.mute(target.scope, target.id),
      {
        method: 'PUT',
        body: {duration},
      },
    );
  }

  unmute(target: PushMuteTarget): Promise<void> {
    return this.api.request(
      Endpoints.notifications.mute(target.scope, target.id),
      {method: 'DELETE'},
    );
  }
}
