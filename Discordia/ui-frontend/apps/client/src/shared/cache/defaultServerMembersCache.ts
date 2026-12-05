import {ServerMembersCache} from './ServerMembersCache';
import {platformServerMembersStorage} from './platformServerMembersStorage';

export const serverMembersCache = new ServerMembersCache(
  platformServerMembersStorage,
);
