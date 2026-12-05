import {EmojiPickerButton as BaseEmojiPickerButton} from './EmojiPickerButtonBase';

/**
 * Variante native: el panel de emojis es siempre un bottomSheet.
 */
export function EmojiPickerButton(
  props: React.ComponentProps<typeof BaseEmojiPickerButton>,
) {
  return (
    <BaseEmojiPickerButton
      {...props}
      presentation={props.presentation === 'inline' ? 'inline' : 'bottomSheet'}
    />
  );
}
