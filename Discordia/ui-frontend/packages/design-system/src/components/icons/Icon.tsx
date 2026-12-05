import {
  Icon as IconifyIcon,
  type IconProps as IconifyIconProps,
} from '@iconify/react';
import {IconName, iconsMap} from './IconsMap';
import {iconSize} from '../../tokens';

export interface IconProps extends Omit<
  IconifyIconProps,
  'icon' | 'name' | 'width' | 'height'
> {
  name: IconName;
  width?: IconifyIconProps['width'];
  height?: IconifyIconProps['height'];
}

export function Icon({
  name,
  width = iconSize.width,
  height = iconSize.height,
  ...props
}: IconProps) {
  return (
    <IconifyIcon
      icon={iconsMap[name]}
      width={width}
      height={height}
      {...props}
    />
  );
}
