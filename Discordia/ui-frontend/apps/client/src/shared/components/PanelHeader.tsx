import type {ReactNode} from 'react';
import {StyleSheet, View} from 'react-native';

import {colors, spacing} from '@discordia/design-system';

type PanelHeaderProps = {
  children: ReactNode;
};

export function PanelHeader({children}: PanelHeaderProps) {
  return <View style={styles.header}>{children}</View>;
}

const styles = StyleSheet.create({
  header: {
    height: 56,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.md,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
});
