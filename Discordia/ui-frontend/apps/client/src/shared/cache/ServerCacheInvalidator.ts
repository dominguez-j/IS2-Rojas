import type {ServerMembersCacheAccess} from './ServerMembersCache';
import type {ChannelMessagesCacheAccess} from './ChannelMessagesCache';
import type {ServerChannelsCacheAccess} from '../../features/server/model/ChannelDirectory';

export class ServerCacheInvalidator {
  constructor(
    private readonly members: ServerMembersCacheAccess,
    private readonly channels: ServerChannelsCacheAccess,
    private readonly messages: ChannelMessagesCacheAccess,
  ) {}

  private revision = 0;

  reconcile(ids: ReadonlySet<string>): void {
    const revision = ++this.revision;
    void this.messages
      .removeMissingServers?.(ids, false)
      .catch(() => undefined);
    void Promise.allSettled([
      this.members.removeMissing?.(ids),
      this.channels.removeMissing?.(ids),
    ]).then(results => {
      if (revision !== this.revision) return;
      const removed = results.some(
        result =>
          result.status === 'fulfilled' &&
          result.value &&
          result.value.size > 0,
      );
      if (removed)
        void this.messages
          .removeMissingServers?.(ids, true)
          .catch(() => undefined);
    });
  }
}
