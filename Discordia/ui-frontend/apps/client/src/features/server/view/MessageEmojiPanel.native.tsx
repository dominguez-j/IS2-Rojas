import {StyleSheet} from 'react-native';
import Animated, {FadeOut, SlideInDown} from 'react-native-reanimated';

import {EmojiMenuContent, spacing} from '@discordia/design-system';
import type {CustomEmojiOption} from '@discordia/design-system';

type MessageEmojiPanelProps = {
  visible: boolean;
  onSelect: (emoji: string) => void;
  customEmojis?: readonly CustomEmojiOption[];
};

export function MessageEmojiPanel({
  visible,
  onSelect,
  customEmojis,
}: MessageEmojiPanelProps) {
  if (!visible) return null;

  return (
    <Animated.View
      testID="message-emoji-panel"
      entering={SlideInDown.duration(180)}
      exiting={FadeOut.duration(120)}
      style={styles.panel}>
      <EmojiMenuContent
        onSelect={onSelect}
        customEmojis={customEmojis}
        style={styles.menu}
      />
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  panel: {
    marginHorizontal: spacing.md,
  },
  menu: {
    width: '100%',
  },
});
