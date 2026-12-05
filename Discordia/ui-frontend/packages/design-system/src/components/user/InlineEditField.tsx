import {useEffect, useRef, useState} from 'react';
import {Pressable, StyleSheet, TextInput, View} from 'react-native';
import type {TextStyle} from 'react-native';

import {colors, fontSizes, radii, spacing} from '../../tokens';
import {CustomScroll} from '../scroll/CustomScroll';
import {EmojiPickerButton} from '../emoji/EmojiPickerButtonBase';
import {EmojiMenuContent} from '../emoji/EmojiMenuContent';
import {InputPlaceholder} from '../InputPlaceholder';
import {ScrollIndicator} from '../scroll/ScrollIndicator';
import {useScrollIndicator} from '../scroll/useScrollIndicator';
import {Text as TextDs} from '../Text';

import {useInlineEditFocus} from '../hooks/useInlineEditFocus';

type FieldName = 'alias' | 'description' | 'statusText';

export type InlineEditFieldProps = {
  label: string;
  field: FieldName;
  multiline?: boolean;
  maxLength?: number;
  placeholder?: string;
  emptyPlaceholder?: string;
  isEditing: boolean;
  value: string;
  onPress: () => void;
  onChangeText: (text: string) => void;
  onBlur: () => void;
  onEmojiSelect: (emoji: string) => void;
  emojiPickerOpen: boolean;
  onEmojiPickerOpenChange: (open: boolean) => void;
};

export function InlineEditField({
  label,
  field,
  multiline = false,
  maxLength,
  placeholder,
  emptyPlaceholder,
  isEditing,
  value,
  onPress,
  onChangeText,
  onBlur,
  onEmojiSelect,
  emojiPickerOpen,
  onEmojiPickerOpenChange,
}: InlineEditFieldProps) {
  const isDescription = field === 'description';
  const inputScroll = useScrollIndicator();
  const [isHovered, setIsHovered] = useState(false);
  const [isFocused, setIsFocused] = useState(false);
  const pickerOpen = emojiPickerOpen;
  const {
    handleInputFocus,
    handleInputBlur,
    handlePickerOpenChange,
    handleSearchFocus,
    handleSearchBlur,
  } = useInlineEditFocus(() => {
    setIsFocused(false);
    onBlur();
  });
  const previousPickerOpenRef = useRef(emojiPickerOpen);
  const selectionTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const inputRef = useRef<TextInput>(null);
  const initialSelectionLength = useRef(value.length);

  useEffect(() => {
    if (!isEditing) initialSelectionLength.current = value.length;
  }, [isEditing, value.length]);

  useEffect(
    () => () => {
      if (selectionTimer.current) clearTimeout(selectionTimer.current);
    },
    [],
  );

  useEffect(() => {
    if (!isEditing) return;

    const end = initialSelectionLength.current;
    const timer = setTimeout(() => {
      selectionTimer.current = null;
      const node = inputRef.current as unknown as {
        setNativeProps?: (props: {
          selection: {start: number; end: number};
        }) => void;
        setSelectionRange?: (start: number, end: number) => void;
      } | null;
      if (typeof node?.setNativeProps === 'function') {
        node.setNativeProps({selection: {start: end, end}});
      } else if (typeof node?.setSelectionRange === 'function') {
        node.setSelectionRange(end, end);
      }
    }, 0);
    selectionTimer.current = timer;

    return () => {
      clearTimeout(timer);
      if (selectionTimer.current === timer) selectionTimer.current = null;
    };
  }, [isEditing]);

  const handleInputFocusWithState = () => {
    setIsFocused(true);
    handleInputFocus();
  };

  const handleInputBlurWithState = () => {
    if (selectionTimer.current) {
      clearTimeout(selectionTimer.current);
      selectionTimer.current = null;
    }
    handleInputBlur();
  };

  useEffect(() => {
    const wasOpen = previousPickerOpenRef.current;
    previousPickerOpenRef.current = emojiPickerOpen;

    if (emojiPickerOpen) {
      handlePickerOpenChange(true);
    } else if (wasOpen) {
      handlePickerOpenChange(false);
    }
  }, [emojiPickerOpen, handlePickerOpenChange]);

  const descriptionCounter =
    maxLength !== undefined ? (
      <View
        style={styles.headerCounterSlot}
        testID={`profile-field-${field}-counter-slot`}>
        {isEditing ? (
          <TextDs variant="hint" style={styles.counter}>
            {`${value.length}/${maxLength}`}
          </TextDs>
        ) : null}
      </View>
    ) : null;

  const header = (
    <View
      style={[
        styles.fieldHeader,
        isDescription && styles.descriptionFieldHeader,
      ]}>
      <TextDs variant="label">{label}</TextDs>
      {isDescription ? (
        <View style={styles.headerControls}>
          {descriptionCounter}
          <View
            style={styles.pickerSlot}
            testID={`profile-field-${field}-emoji-slot`}>
            {isEditing ? (
              <EmojiPickerButton
                presentation="inline"
                onSelect={onEmojiSelect}
                open={emojiPickerOpen}
                onOpenChange={open => {
                  onEmojiPickerOpenChange(open);
                  handlePickerOpenChange(open);
                }}
                onSearchFocus={handleSearchFocus}
                onSearchBlur={handleSearchBlur}
              />
            ) : null}
          </View>
        </View>
      ) : null}
    </View>
  );

  const displayValue =
    value || (emptyPlaceholder ?? `Sin ${label.toLowerCase()}`);
  const counter =
    maxLength !== undefined && !isDescription ? (
      <View
        style={styles.counterSlot}
        testID={`profile-field-${field}-counter-slot`}>
        {isEditing ? (
          <TextDs variant="hint" style={styles.counter}>
            {`${value.length}/${maxLength}`}
          </TextDs>
        ) : null}
      </View>
    ) : null;

  if (!isEditing) {
    return (
      <View style={styles.fieldWrap}>
        {header}
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Editar ${label}`}
          style={[
            styles.fieldContainer,
            multiline ? styles.fieldContainerLarge : null,
            !multiline ? styles.fieldContainerSingleLine : null,
            isHovered && styles.fieldContainerHighlighted,
          ]}
          testID={`profile-field-${field}-surface`}
          onHoverIn={() => setIsHovered(true)}
          onHoverOut={() => setIsHovered(false)}
          onPress={onPress}>
          {multiline ? (
            <CustomScroll style={styles.multilineScroll}>
              <TextDs
                variant="body"
                style={[
                  styles.fieldValue,
                  multiline ? styles.fieldValueMultiline : null,
                ]}>
                {displayValue}
              </TextDs>
            </CustomScroll>
          ) : (
            <TextDs variant="body" style={styles.fieldValue}>
              {displayValue}
            </TextDs>
          )}
        </Pressable>
        {counter}
      </View>
    );
  }

  return (
    <View style={styles.fieldWrap}>
      {header}
      <Pressable
        style={[
          styles.fieldContainer,
          multiline ? styles.fieldContainerLarge : null,
          !multiline ? styles.fieldContainerSingleLine : null,
          (isHovered || isFocused || pickerOpen) &&
            styles.fieldContainerHighlighted,
        ]}
        accessible={false}
        testID={`profile-field-${field}-surface`}
        onHoverIn={() => setIsHovered(true)}
        onHoverOut={() => setIsHovered(false)}>
        {multiline ? (
          <View
            style={styles.inputScrollWrap}
            onLayout={inputScroll.onViewportLayout}>
            <TextInput
              ref={inputRef}
              style={[styles.editInput, styles.editInputLarge]}
              accessibilityLabel={label}
              testID={`profile-field-${field}-input`}
              placeholder={placeholder}
              placeholderTextColor="transparent"
              value={value}
              maxLength={maxLength}
              onChangeText={onChangeText}
              onContentSizeChange={inputScroll.onTextContentSize}
              onScroll={inputScroll.onTextScroll}
              onFocus={handleInputFocusWithState}
              multiline
              autoFocus
              onBlur={handleInputBlurWithState}
            />
            {!value && placeholder ? (
              <InputPlaceholder
                text={placeholder}
                style={styles.placeholderMultiline}
              />
            ) : null}
            <ScrollIndicator
              trackHeight={inputScroll.trackHeight}
              thumbFraction={inputScroll.thumbFraction}
              thumbOffset={inputScroll.thumbOffset}
              onLayoutTrack={inputScroll.onLayout}
              onThumbDrag={inputScroll.scrollTextTo}
            />
          </View>
        ) : (
          <View style={styles.inputBox}>
            <TextInput
              ref={inputRef}
              style={styles.editInput}
              accessibilityLabel={label}
              placeholder={placeholder}
              placeholderTextColor="transparent"
              value={value}
              maxLength={maxLength}
              testID={`profile-field-${field}-input`}
              onChangeText={onChangeText}
              autoFocus
              onFocus={handleInputFocusWithState}
              onBlur={handleInputBlurWithState}
            />
            {!value && placeholder ? (
              <InputPlaceholder text={placeholder} style={styles.placeholder} />
            ) : null}
          </View>
        )}
      </Pressable>
      {counter}
      {/* Mismo criterio que el chat: el panel se abre en el flujo del campo
          (sin popover ni bottom sheet) y el contenido de abajo baja solo. */}
      {isDescription && pickerOpen ? (
        <EmojiMenuContent
          onSelect={onEmojiSelect}
          onSearchFocus={handleSearchFocus}
          onSearchBlur={handleSearchBlur}
          style={styles.emojiPanel}
        />
      ) : null}
    </View>
  );
}

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

const hideNativeScrollbar = {
  scrollbarWidth: 'none',
} as unknown as TextStyle;

const styles = StyleSheet.create({
  fieldWrap: {
    width: '100%',
    gap: spacing.xs,
  },
  fieldContainer: {
    width: '100%',
    backgroundColor: colors.input,
    borderRadius: radii.md,
    padding: spacing.sm,
    gap: spacing.xs,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  fieldContainerHighlighted: {
    borderWidth: 1,
    borderColor: colors.accent,
  },
  fieldContainerLarge: {
    height: 128,
  },
  fieldContainerSingleLine: {
    height: 40,
    justifyContent: 'center',
  },
  fieldHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    minHeight: 28,
  },
  descriptionFieldHeader: {
    minHeight: 36,
  },
  headerControls: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  headerCounterSlot: {
    minWidth: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
  },
  pickerSlot: {
    width: 36,
    height: 36,
  },
  fieldValue: {
    color: colors.textPrimary,
    borderWidth: 1,
    borderColor: 'transparent',
    paddingRight: spacing.sm,
  },
  fieldValueMultiline: {
    paddingRight: spacing.lg,
  },
  editInput: {
    backgroundColor: 'transparent',
    color: colors.textPrimary,
    padding: 0,
    paddingRight: spacing.sm,
    fontSize: 14,
    borderWidth: 0,
    ...noNativeFocusRing,
  },
  editInputLarge: {
    flex: 1,
    textAlignVertical: 'top',
    paddingRight: spacing.lg,
    ...hideNativeScrollbar,
  },
  inputBox: {
    flex: 1,
    minWidth: 0,
    position: 'relative',
  },
  placeholder: {
    left: 0,
    right: spacing.sm,
    top: 0,
    fontSize: 14,
  },
  placeholderMultiline: {
    left: 0,
    right: spacing.lg,
    top: 0,
    fontSize: 14,
  },
  inputScrollWrap: {
    position: 'relative',
    flex: 1,
  },
  multilineScroll: {
    flex: 1,
  },
  counter: {
    color: colors.textMuted,
  },
  emojiPanel: {
    borderRadius: radii.md,
  },
  counterSlot: {
    width: '100%',
    height: fontSizes.hint + spacing.xs,
    alignItems: 'flex-end',
    justifyContent: 'center',
  },
});
