import {Icon} from '@discordia/design-system';

import type {Channel} from '../../features/server/model/ServerModel';

const kindIcon: Record<
  Channel['kind'],
  'channelText' | 'channelAnnouncement' | 'channelVoice'
> = {
  text: 'channelText',
  announcement: 'channelAnnouncement',
  voice: 'channelVoice',
};

type ChannelIconProps = {
  kind: Channel['kind'];
  color: string;
  size?: number;
};

export function ChannelIcon({kind, color, size = 18}: ChannelIconProps) {
  return (
    <Icon name={kindIcon[kind]} color={color} width={size} height={size} />
  );
}
