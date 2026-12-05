import {ServerChannelsCache} from '../../features/server/data/ServerChannelsCache';
import {createSnapshotStorage} from './createSnapshotStorage';

export const serverChannelsCache = new ServerChannelsCache(
  createSnapshotStorage('discordia-server-channels-cache'),
);
