import {ServerCacheInvalidator} from '../ServerCacheInvalidator';
import type {ServerMembersCacheAccess} from '../ServerMembersCache';
import type {ChannelMessagesCacheAccess} from '../ChannelMessagesCache';
import type {ServerChannelsCacheAccess} from '../../../features/server/model/ChannelDirectory';

it('starts all cleanups without waiting for slow storage or failing adapters', () => {
  const members = {removeMissing: jest.fn(() => new Promise<void>(() => {}))};
  const channels = {
    removeMissing: jest.fn().mockRejectedValue(new Error('storage')),
  };
  const messages = {
    removeMissingServers: jest.fn().mockResolvedValue(undefined),
  };
  const invalidator = new ServerCacheInvalidator(
    members as unknown as ServerMembersCacheAccess,
    channels as unknown as ServerChannelsCacheAccess,
    messages as unknown as ChannelMessagesCacheAccess,
  );
  const allowed = new Set(['s1']);
  expect(invalidator.reconcile(allowed)).toBeUndefined();
  expect(members.removeMissing).toHaveBeenCalledWith(allowed);
  expect(channels.removeMissing).toHaveBeenCalledWith(allowed);
  expect(messages.removeMissingServers).toHaveBeenCalledWith(allowed, false);
});

it('purges unassociated histories only after detecting an actual server removal', async () => {
  const members = {
    removeMissing: jest.fn().mockResolvedValue(new Set(['gone'])),
  };
  const channels = {removeMissing: jest.fn().mockResolvedValue(new Set())};
  const messages = {
    removeMissingServers: jest.fn().mockResolvedValue(undefined),
  };
  const invalidator = new ServerCacheInvalidator(
    members as unknown as ServerMembersCacheAccess,
    channels as unknown as ServerChannelsCacheAccess,
    messages as unknown as ChannelMessagesCacheAccess,
  );
  const allowed = new Set(['kept']);
  invalidator.reconcile(allowed);
  for (let i = 0; i < 8; i++) await Promise.resolve();
  expect(messages.removeMissingServers.mock.calls).toEqual([
    [allowed, false],
    [allowed, true],
  ]);
});
