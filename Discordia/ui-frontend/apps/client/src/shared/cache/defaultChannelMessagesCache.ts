import {ChannelMessagesCache} from './ChannelMessagesCache';
import {platformChannelMessagesStorage} from './platformChannelMessagesStorage';

export const channelMessagesCache = new ChannelMessagesCache(
  platformChannelMessagesStorage,
);
