import type {CustomEmojiOption} from '@discordia/design-system';

type MessageEmojiPanelProps = {
  visible: boolean;
  onSelect: (emoji: string) => void;
  customEmojis?: readonly CustomEmojiOption[];
};

export function MessageEmojiPanel(_props: MessageEmojiPanelProps) {
  return null;
}
