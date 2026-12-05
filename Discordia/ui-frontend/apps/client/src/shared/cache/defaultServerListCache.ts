import {ServerListCache} from '../../features/server/data/ServerListCache';
import {createSnapshotStorage} from './createSnapshotStorage';

export const serverListCache = new ServerListCache(
  createSnapshotStorage('discordia-server-list-cache'),
);
