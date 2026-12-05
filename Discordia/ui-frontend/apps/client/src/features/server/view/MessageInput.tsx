import {useEffect, useRef, useState} from 'react';
import {
  Keyboard,
  Platform,
  Pressable,
  StyleSheet,
  TextInput,
  View,
} from 'react-native';
import type {TextStyle} from 'react-native';
import type {CustomEmojiOption} from '@discordia/design-system';

import {
  EmojiPickerButton,
  Icon,
  InputPlaceholder,
  ScrollIndicator,
  Text,
  colors,
  fontSizes,
  radii,
  spacing,
  useScrollIndicator,
} from '@discordia/design-system';

import {AttachmentList} from '../../../shared/components/AttachmentList';
import {AttachmentTransferNotice} from '../../../shared/attachments/AttachmentTransferNotice';
import type {AttachmentTransferControls} from '../../../shared/attachments/useAttachmentTransfers';
import {useAttachmentPicker} from '../../../shared/hooks/useAttachmentPicker';
import {MAX_MESSAGE_LENGTH, clampMessageDraft} from '../model/MessageDraft';
import {
  filterMentionCandidates,
  findMentionQuery,
  insertMention,
  type MentionCandidate,
} from '../model/MentionCandidates';
import {MentionSuggestions} from './MentionSuggestions';
import {
  MAX_MESSAGE_INPUT_HEIGHT,
  MIN_MESSAGE_INPUT_HEIGHT,
  resolveMessageInputHeight,
} from './messageInputHeight';
import {remeasureMessageInput} from './remeasureMessageInput';
import {MessageEmojiPanel} from './MessageEmojiPanel';

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

const hideNativeScrollbar = {
  scrollbarWidth: 'none',
} as unknown as TextStyle;

export function MessageInput({
  channelName,
  placeholder,
  value,
  onChangeText,
  onSubmit,
  attachmentTransfer,
  blocked = false,
  blockedPlaceholder = 'No podés enviar mensajes en este canal',
  customEmojis,
  mentionCandidates = [],
}: {
  channelName?: string;
  placeholder?: string;
  value: string;
  onChangeText: (text: string) => void;
  onSubmit?: () => void;
  attachmentTransfer?: AttachmentTransferControls;
  /** Sin permiso de envío: input no editable, sin adjuntar ni emojis, placeholder de bloqueo. */
  blocked?: boolean;
  /** Motivo del bloqueo (server vs canal); el placeholder normal solo aplica si no está bloqueado. */
  blockedPlaceholder?: string;
  /** Emojis con imagen del servidor que se suman al selector. */
  customEmojis?: readonly CustomEmojiOption[];
  /** Miembros y roles disponibles para completar `@`. */
  mentionCandidates?: readonly MentionCandidate[];
}) {
  const [focused, setFocused] = useState(false);
  const [inputHeight, setInputHeight] = useState(MIN_MESSAGE_INPUT_HEIGHT);
  const [keyboardVisible, setKeyboardVisible] = useState(false);
  const [emojiPickerOpen, setEmojiPickerOpen] = useState(false);
  const [selection, setSelection] = useState({
    start: value.length,
    end: value.length,
  });
  const [forcedSelection, setForcedSelection] = useState<{
    start: number;
    end: number;
  } | null>(null);
  const [activeMentionIndex, setActiveMentionIndex] = useState(0);
  const [dismissedMentionStart, setDismissedMentionStart] = useState<
    number | null
  >(null);
  const inputScroll = useScrollIndicator();
  const {
    selection: attachment,
    pickerError,
    pickFile,
    removeFile,
  } = useAttachmentPicker();
  const [attachHovered, setAttachHovered] = useState(false);
  const [attachFocused, setAttachFocused] = useState(false);
  const transferProgress = attachmentTransfer?.progress;
  const submitAttachment =
    attachmentTransfer &&
    attachment?.problems?.length === 0 &&
    !transferProgress
      ? () => attachmentTransfer.start(attachment.file, removeFile)
      : undefined;
  const submit = blocked
    ? undefined
    : attachment
      ? submitAttachment
      : value.trim() && !transferProgress?.holdsDraft
        ? onSubmit
        : undefined;
  const inputRef = useRef<TextInput>(null);
  const inputFocusedRef = useRef(false);
  const previousLengthRef = useRef(value.length);

  useEffect(() => {
    const show = Keyboard.addListener('keyboardDidShow', () => {
      setKeyboardVisible(true);
      if (inputFocusedRef.current) {
        setEmojiPickerOpen(false);
      }
    });
    const hide = Keyboard.addListener('keyboardDidHide', () =>
      setKeyboardVisible(false),
    );

    return () => {
      show.remove();
      hide.remove();
    };
  }, []);

  // Al borrar, el evento del sistema no siempre achica la caja: en web mide
  // `scrollHeight`, que nunca baja de la altura actual. Se re-mide cuando el
  // valor confirmado se acorta. También cubre el vaciado por props (envío) y
  // el cambio de conversación; el crecimiento lo siguen resolviendo los
  // eventos y el vaciado por teclado ya lo resetea `onChangeText`.
  useEffect(() => {
    const previousLength = previousLengthRef.current;
    previousLengthRef.current = value.length;

    if (value.length >= previousLength) {
      return;
    }
    // En native la re-medición es nula: el encogido llega por evento.
    const measured =
      value.length === 0
        ? MIN_MESSAGE_INPUT_HEIGHT
        : remeasureMessageInput(inputRef.current);
    if (measured === null) {
      return;
    }
    const nextHeight = resolveMessageInputHeight(measured);
    // Sincroniza la caja con la medición real del textarea (sistema externo):
    // en web el encogido no llega por evento.
    setInputHeight(previous =>
      previous === nextHeight ? previous : nextHeight,
    );
  }, [value]);

  const visibleInputHeight = Math.min(inputHeight, MAX_MESSAGE_INPUT_HEIGHT);
  const placeholderText = blocked
    ? blockedPlaceholder
    : (placeholder ??
      (channelName ? `Enviar mensaje a #${channelName}` : 'Escribir mensaje'));
  const compactComposer =
    Platform.OS !== 'web' && (keyboardVisible || emojiPickerOpen);
  const cursor = Math.min(selection.end, value.length);
  const mentionToken = !blocked ? findMentionQuery(value, cursor) : null;
  const mentionOptions = mentionToken
    ? filterMentionCandidates(mentionCandidates, mentionToken.query)
    : [];
  const mentionOpen =
    focused &&
    mentionToken !== null &&
    mentionOptions.length > 0 &&
    mentionToken.start !== dismissedMentionStart;
  const activeMentionOption = mentionOpen
    ? mentionOptions[Math.min(activeMentionIndex, mentionOptions.length - 1)]
    : undefined;

  const selectMention = (candidate: MentionCandidate) => {
    if (!mentionToken) return;
    const inserted = insertMention(
      value,
      mentionToken.start,
      cursor,
      candidate,
    );
    const text = clampMessageDraft(inserted.text);
    const nextCursor = Math.min(inserted.cursor, text.length);
    onChangeText(text);
    setSelection({start: nextCursor, end: nextCursor});
    setForcedSelection({start: nextCursor, end: nextCursor});
    setDismissedMentionStart(null);
    setActiveMentionIndex(0);
    inputRef.current?.focus();
  };

  return (
    <View>
      {blocked ? null : (
        <AttachmentList
          filename={attachment?.file.name ?? null}
          problems={attachment?.problems ?? null}
          pickerError={pickerError}
          readyToSend={attachmentTransfer !== undefined}
          onRemove={transferProgress ? undefined : removeFile}
        />
      )}
      {transferProgress ? (
        <AttachmentTransferNotice
          progress={transferProgress}
          showFilename={!attachment}
        />
      ) : null}
      <View style={styles.composer}>
        {mentionOpen ? (
          <View style={styles.mentionPopup}>
            <MentionSuggestions
              candidates={mentionOptions}
              activeIndex={Math.min(
                activeMentionIndex,
                mentionOptions.length - 1,
              )}
              onSelect={selectMention}
            />
          </View>
        ) : null}
        <View testID="message-input-toolbar" style={styles.toolbar}>
          {value ? (
            <Text
              variant="hint"
              testID="message-input-counter"
              style={styles.counter}>
              {`${value.length}/${MAX_MESSAGE_LENGTH} · quedan ${
                MAX_MESSAGE_LENGTH - value.length
              }`}
            </Text>
          ) : null}
          <View
            style={[
              styles.container,
              focused && styles.containerFocused,
              blocked && styles.containerBlocked,
              compactComposer &&
                (value
                  ? styles.containerNearKeyboardWithCounter
                  : styles.containerNearKeyboard),
            ]}>
            <View
              testID="message-input-viewport"
              onLayout={inputScroll.onViewportLayout}
              style={[styles.inputViewport, {height: visibleInputHeight}]}>
              <View style={styles.inputScroll}>
                <TextInput
                  testID="message-input"
                  ref={inputRef}
                  style={[
                    styles.input,
                    noNativeFocusRing,
                    hideNativeScrollbar,
                    {height: visibleInputHeight},
                  ]}
                  multiline
                  maxLength={MAX_MESSAGE_LENGTH}
                  scrollEnabled={inputHeight > MAX_MESSAGE_INPUT_HEIGHT}
                  textAlignVertical="top"
                  editable={!blocked}
                  placeholder={placeholderText}
                  placeholderTextColor="transparent"
                  value={value}
                  selection={forcedSelection ?? undefined}
                  onChangeText={rawText => {
                    const text = clampMessageDraft(rawText);

                    if (text.length === 0) {
                      setInputHeight(MIN_MESSAGE_INPUT_HEIGHT);
                    }
                    setForcedSelection(null);
                    setDismissedMentionStart(null);
                    setActiveMentionIndex(0);
                    onChangeText(text);
                  }}
                  onSelectionChange={event =>
                    setSelection(event.nativeEvent.selection)
                  }
                  onContentSizeChange={event => {
                    const nextHeight = resolveMessageInputHeight(
                      event.nativeEvent.contentSize.height,
                    );
                    setInputHeight(previous =>
                      previous === nextHeight ? previous : nextHeight,
                    );
                    inputScroll.onTextContentSize(event);
                  }}
                  onScroll={inputScroll.onTextScroll}
                  onKeyPress={event => {
                    const key = event.nativeEvent.key;
                    if (Platform.OS === 'web' && mentionOpen) {
                      if (key === 'ArrowDown') {
                        event.preventDefault();
                        setActiveMentionIndex(
                          current => (current + 1) % mentionOptions.length,
                        );
                        return;
                      }
                      if (key === 'ArrowUp') {
                        event.preventDefault();
                        setActiveMentionIndex(
                          current =>
                            (current - 1 + mentionOptions.length) %
                            mentionOptions.length,
                        );
                        return;
                      }
                      if (
                        (key === 'Enter' || key === 'Tab') &&
                        activeMentionOption
                      ) {
                        event.preventDefault();
                        selectMention(activeMentionOption);
                        return;
                      }
                      if (key === 'Escape') {
                        event.preventDefault();
                        setDismissedMentionStart(mentionToken?.start ?? null);
                        return;
                      }
                    }
                    if (Platform.OS === 'web' && key === 'Enter') {
                      event.preventDefault();
                      submit?.();
                    }
                  }}
                  onSubmitEditing={submit}
                  returnKeyType={submit ? 'send' : 'default'}
                  submitBehavior={submit ? 'submit' : 'newline'}
                  onFocus={() => {
                    inputFocusedRef.current = true;
                    setFocused(true);
                    setActiveMentionIndex(0);
                    setEmojiPickerOpen(false);
                  }}
                  onBlur={() => {
                    inputFocusedRef.current = false;
                    setFocused(false);
                  }}
                />
                {value ? null : (
                  <InputPlaceholder
                    text={placeholderText}
                    style={styles.placeholder}
                  />
                )}
                {inputHeight > MAX_MESSAGE_INPUT_HEIGHT ? (
                  <ScrollIndicator
                    trackHeight={inputScroll.trackHeight}
                    thumbFraction={inputScroll.thumbFraction}
                    thumbOffset={inputScroll.thumbOffset}
                    testID="message-input-scroll-indicator"
                    color={colors.placeholder}
                    onLayoutTrack={inputScroll.onLayout}
                    onThumbDrag={inputScroll.scrollTextTo}
                  />
                ) : null}
              </View>
            </View>
            {blocked ? null : (
              <EmojiPickerButton
                accessibilityLabel="Insertar emoji en el mensaje"
                presentation="inline"
                customEmojis={customEmojis}
                onOpenChange={setEmojiPickerOpen}
                onSelect={emoji =>
                  onChangeText(clampMessageDraft(`${value}${emoji}`))
                }
              />
            )}
            {blocked ? null : (
              <View style={styles.attachControl}>
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Adjuntar archivo"
                  disabled={transferProgress !== undefined}
                  accessibilityState={{
                    disabled: transferProgress !== undefined,
                  }}
                  onHoverIn={() => setAttachHovered(true)}
                  onHoverOut={() => setAttachHovered(false)}
                  onFocus={() => setAttachFocused(true)}
                  onBlur={() => setAttachFocused(false)}
                  onPress={() => void pickFile()}
                  style={({pressed}) => [
                    styles.iconButton,
                    attachHovered && styles.attachHovered,
                    attachFocused && styles.attachFocused,
                    pressed && styles.sendPressed,
                  ]}>
                  <Icon
                    name="attachFile"
                    color={colors.textMuted}
                    width={20}
                    height={20}
                  />
                </Pressable>
                {attachHovered || attachFocused ? (
                  <View
                    pointerEvents="none"
                    style={styles.attachTooltip}
                    accessibilityElementsHidden
                    importantForAccessibility="no-hide-descendants">
                    <Text variant="hint">Adjuntar archivo</Text>
                  </View>
                ) : null}
              </View>
            )}
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Enviar mensaje"
              accessibilityState={{disabled: !submit}}
              disabled={!submit}
              style={({pressed}) => [
                styles.iconButton,
                styles.sendButton,
                !submit && styles.sendDisabled,
                pressed && styles.sendPressed,
              ]}
              onPress={submit}>
              <Icon
                name="send"
                color={colors.accentText}
                width={20}
                height={20}
              />
            </Pressable>
          </View>
        </View>
        <MessageEmojiPanel
          visible={emojiPickerOpen}
          customEmojis={customEmojis}
          onSelect={emoji =>
            onChangeText(clampMessageDraft(`${value}${emoji}`))
          }
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    margin: spacing.md,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  containerFocused: {
    borderColor: colors.accent,
  },
  // Sin permiso de envío el composer se atenúa: la línea de borde y la fila de
  // botones ya no importan, y el placeholder del bloqueo lleva el mensaje.
  containerBlocked: {
    opacity: 0.6,
  },
  composer: {
    position: 'relative',
  },
  mentionPopup: {
    position: 'absolute',
    left: spacing.md,
    right: spacing.md,
    bottom: '100%',
    marginBottom: spacing.xs,
    zIndex: 30,
    elevation: 8,
  },
  toolbar: {
    position: 'relative',
  },
  attachControl: {
    position: 'relative',
    zIndex: 1,
  },
  attachHovered: {
    backgroundColor: colors.iconButtonHover,
  },
  attachFocused: {
    borderWidth: 1,
    borderColor: colors.accent,
  },
  attachTooltip: {
    position: 'absolute',
    right: 0,
    bottom: '100%',
    marginBottom: spacing.xs,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.card,
    minWidth: 110,
    alignItems: 'center',
  },
  input: {
    flex: 1,
    minWidth: 0,
    color: colors.textPrimary,
    fontSize: fontSizes.input,
    // Mismo estilo midiendo una línea o varias: si el padding o la
    // alineación variaran con la altura medida, Android entraría en bucle.
    lineHeight: 20,
    paddingVertical: spacing.sm,
  },
  placeholder: {
    left: 0,
    right: 0,
    top: spacing.sm,
    fontSize: fontSizes.input,
    lineHeight: 20,
  },
  inputViewport: {
    position: 'relative',
    flex: 1,
    minWidth: 0,
  },
  inputScroll: {
    position: 'relative',
    flex: 1,
  },
  iconButton: {
    width: 36,
    height: 36,
    borderRadius: radii.md,
    alignItems: 'center',
    justifyContent: 'center',
  },
  counter: {
    position: 'absolute',
    top: 0,
    right: spacing.md,
    textAlign: 'right',
  },
  containerNearKeyboard: {
    marginTop: 0,
    marginBottom: 0,
  },
  containerNearKeyboardWithCounter: {
    marginTop: spacing.md,
    marginBottom: 0,
  },
  sendButton: {
    backgroundColor: colors.accent,
  },
  sendDisabled: {
    opacity: 0.45,
  },
  sendPressed: {
    opacity: 0.7,
  },
});
