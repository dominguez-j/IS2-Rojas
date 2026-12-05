export type PushMuteTarget = {
  scope: 'server' | 'channel' | 'user';
  id: string;
  label: string;
};

export type PushMuteStatus = {
  muted: boolean;
  mutedUntil: string | null;
};

export interface PushMuteRepository {
  get(target: PushMuteTarget, signal?: AbortSignal): Promise<PushMuteStatus>;
  mute(target: PushMuteTarget, duration: string): Promise<PushMuteStatus>;
  unmute(target: PushMuteTarget): Promise<void>;
}
