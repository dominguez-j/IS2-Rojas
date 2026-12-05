import type {ChannelType} from '@discordia/contracts';

export interface CreateChannelRepository {
  createChannel(
    serverId: string,
    name: string,
    type: ChannelType,
    categoryId?: string,
    topic?: string,
  ): Promise<void>;
}
