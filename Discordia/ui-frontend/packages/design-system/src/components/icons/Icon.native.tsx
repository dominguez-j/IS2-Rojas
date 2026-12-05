import MaterialIcons from '@expo/vector-icons/MaterialIcons';

import {iconSize} from '../../tokens';
import type {IconProps} from './Icon';
import {nativeIconsMap} from './IconsMap';

function numericSize(
  value: IconProps['width'] | IconProps['height'],
  fallback: number,
) {
  if (typeof value === 'number') return value;

  const parsed =
    typeof value === 'string' ? Number.parseFloat(value) : Number.NaN;
  return Number.isFinite(parsed) ? parsed : fallback;
}

export function Icon({
  name,
  width = iconSize.width,
  height = iconSize.height,
  color,
}: IconProps) {
  const size = Math.min(
    numericSize(width, iconSize.width),
    numericSize(height, iconSize.height),
  );

  return (
    <MaterialIcons
      name={nativeIconsMap[name]}
      size={size}
      color={typeof color === 'string' ? color : undefined}
    />
  );
}
