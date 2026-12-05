import {useState} from 'react';
import {Pressable, StyleSheet, TextInput, View} from 'react-native';
import type {TextStyle} from 'react-native';

import {colors, minTouchTarget, radii, spacing} from '../../tokens';
import {EmojiPickerButton} from '../emoji/EmojiPickerButtonBase';
import {EmojiMenuContent} from '../emoji/EmojiMenuContent';
import {Icon} from '../icons/Icon';
import {InputPlaceholder} from '../InputPlaceholder';
import {Text} from '../Text';
import {preserveFocusProps} from '../preserveFocusProps';

import {USER_STATUS_TEXT_MAX_LENGTH} from './types';
import {useInlineEditFocus} from '../hooks/useInlineEditFocus';

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

export type CustomStatusProps = {
  value: string;
  editable?: boolean;
  presentation?: 'profile' | 'field';
  compact?: boolean;
  centered?: boolean;
  emptyLabel?: string;
  bubble?: boolean;
  onSave?: (value: string) => void;
  onDelete?: () => void;
  testID?: string;
  emojiPickerOpen?: boolean;
  onEmojiPickerOpenChange?: (open: boolean) => void;
};

export function CustomStatus({
  value,
  editable = false,
  presentation = 'profile',
  compact = false,
  centered = false,
  emptyLabel,
  bubble = false,
  onSave,
  onDelete,
  testID = 'custom-status',
  emojiPickerOpen: emojiPickerOpenProp,
  onEmojiPickerOpenChange,
}: CustomStatusProps) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState('');
  const [actionsVisible, setActionsVisible] = useState(false);
  const [internalEmojiPickerOpen, setInternalEmojiPickerOpen] = useState(false);
  const emojiPickerOpen = emojiPickerOpenProp ?? internalEmojiPickerOpen;
  const [isHovered, setIsHovered] = useState(false);
  const hasValue = Boolean(value.trim());
  const {
    handleInputFocus,
    handleInputBlur,
    handlePickerOpenChange,
    handleSearchFocus,
    handleSearchBlur,
  } = useInlineEditFocus(() => {
    setEditing(false);
    setInternalEmojiPickerOpen(false);
    onEmojiPickerOpenChange?.(false);
  });

  const setEmojiPickerOpen = (open: boolean) => {
    setInternalEmojiPickerOpen(open);
    onEmojiPickerOpenChange?.(open);
  };

  const cancelEditing = () => {
    setEditing(false);
    setEmojiPickerOpen(false);
  };

  const startEditing = () => {
    setDraft(value);
    setEditing(true);
    setActionsVisible(false);
  };

  const save = () => {
    onSave?.(draft.trim().slice(0, USER_STATUS_TEXT_MAX_LENGTH));
    setEditing(false);
    setEmojiPickerOpen(false);
  };

  const content = editing ? (
    <View style={styles.inputBox}>
      <TextInput
        accessibilityLabel="Estado personalizado"
        autoFocus
        maxLength={USER_STATUS_TEXT_MAX_LENGTH}
        onBlur={handleInputBlur}
        onChangeText={setDraft}
        onFocus={handleInputFocus}
        onSubmitEditing={save}
        placeholder="¿Qué estás haciendo?"
        placeholderTextColor="transparent"
        returnKeyType="done"
        style={styles.input}
        testID={`${testID}-input`}
        value={draft}
      />
      {draft ? null : (
        <InputPlaceholder
          text="¿Qué estás haciendo?"
          style={styles.placeholder}
        />
      )}
    </View>
  ) : (
    <Text
      testID={`${testID}-text`}
      variant={hasValue ? 'muted' : 'hint'}
      numberOfLines={compact ? 1 : 2}
      style={styles.statusText}>
      {value.trim() ||
        (editable ? emptyLabel || '¿Qué estás haciendo?' : emptyLabel || '')}
    </Text>
  );

  if (!editable && !hasValue && !emptyLabel) return null;

  const appendEmoji = (emoji: string) => {
    setDraft(current =>
      current.length + emoji.length <= USER_STATUS_TEXT_MAX_LENGTH
        ? current + emoji
        : current,
    );
  };

  const fieldHeader =
    presentation === 'field' ? (
      <View style={styles.editorHeader} testID={`${testID}-editor-header`}>
        <Text variant="label">Estado personalizado</Text>
        <View style={styles.headerControls}>
          <View style={styles.counterSlot} testID={`${testID}-counter-slot`}>
            {editing ? (
              <Text variant="hint" style={styles.counter}>
                {`${draft.length}/${USER_STATUS_TEXT_MAX_LENGTH}`}
              </Text>
            ) : null}
          </View>
          {editing ? (
            <EmojiPickerButton
              presentation="inline"
              accessibilityLabel="Insertar emoji en el estado"
              onSelect={appendEmoji}
              onSearchFocus={handleSearchFocus}
              onSearchBlur={handleSearchBlur}
              open={emojiPickerOpen}
              onOpenChange={open => {
                setEmojiPickerOpen(open);
                if (open) {
                  handlePickerOpenChange(true);
                }
                // Si se cierra (open=false), no llamamos handlePickerOpenChange(false)
                // para no disparar el blur check. El input mantiene el foco.
              }}
            />
          ) : (
            <View style={styles.pickerSlot} />
          )}
        </View>
      </View>
    ) : null;

  const wrapperStyle = [
    styles.wrap,
    presentation === 'field' && styles.wrapField,
    compact && styles.wrapCompact,
    centered && styles.wrapCentered,
  ];
  const surfaceStyle = [
    styles.surface,
    presentation === 'field' && styles.fieldSurface,
    compact && styles.surfaceCompact,
    editing && styles.inputSurface,
    editing && (editing || emojiPickerOpen) && styles.surfaceFocused,
    !editing && isHovered && styles.surfaceFocused,
    editable && !editing && styles.surfaceActionsSpace,
    bubble && styles.surfaceBubble,
  ];
  const surface = (
    <View
      style={presentation === 'field' ? styles.fieldSlot : undefined}
      testID={`${testID}-field-slot`}>
      {fieldHeader}
      <View
        style={surfaceStyle}
        testID={`${testID}-${editing ? 'input-surface' : 'surface'}`}>
        {bubble && <View style={styles.bubbleTailBorder} />}
        {bubble && <View style={styles.bubbleTail} />}
        {editable && !editing ? (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={
              hasValue
                ? 'Mostrar acciones del estado personalizado'
                : 'Agregar estado personalizado'
            }
            onPress={() => {
              if (!hasValue) {
                startEditing();
              } else {
                setActionsVisible(current => !current);
              }
            }}
            style={styles.statusPressable}>
            {content}
          </Pressable>
        ) : (
          content
        )}
        {editable && editing ? (
          <View style={styles.editorActions} {...preserveFocusProps}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Guardar estado personalizado"
              onPress={save}
              style={styles.textAction}
              {...preserveFocusProps}>
              <Text variant="hint" style={styles.saveLabel}>
                Guardar
              </Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Cancelar edición del estado"
              onPress={cancelEditing}
              style={styles.textAction}
              {...preserveFocusProps}>
              <Text variant="hint">Cancelar</Text>
            </Pressable>
          </View>
        ) : null}
        {editable &&
        (presentation === 'field' || actionsVisible || !hasValue) &&
        !editing ? (
          <View style={styles.actions}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Editar estado personalizado"
              onPress={startEditing}
              style={styles.iconAction}>
              <Icon
                name="edit"
                color={colors.textMuted}
                width={16}
                height={16}
              />
            </Pressable>
            {hasValue ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Eliminar estado personalizado"
                onPress={() => {
                  onDelete?.();
                  setActionsVisible(false);
                }}
                style={styles.iconAction}>
                <Icon
                  name="delete"
                  color={colors.danger}
                  width={16}
                  height={16}
                />
              </Pressable>
            ) : null}
          </View>
        ) : null}
      </View>
    </View>
  );

  return editing ? (
    <View style={wrapperStyle} testID={testID}>
      {surface}
      {/* Mismo criterio que el chat: el panel vive en el flujo del campo. */}
      {presentation === 'field' && emojiPickerOpen ? (
        <EmojiMenuContent
          onSelect={appendEmoji}
          onSearchFocus={handleSearchFocus}
          onSearchBlur={handleSearchBlur}
          style={styles.emojiPanel}
        />
      ) : null}
    </View>
  ) : (
    <Pressable
      onHoverIn={() => {
        setIsHovered(true);
        setActionsVisible(true);
      }}
      onHoverOut={() => {
        setIsHovered(false);
        setActionsVisible(false);
      }}
      style={wrapperStyle}
      testID={testID}>
      {surface}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  wrap: {
    alignSelf: 'flex-start',
    maxWidth: '100%',
    position: 'relative',
  },
  wrapField: {
    alignSelf: 'stretch',
    width: '100%',
    paddingBottom: 0,
  },
  emojiPanel: {
    marginTop: spacing.xs,
    borderRadius: radii.md,
  },
  wrapCompact: {
    paddingBottom: 0,
    minWidth: 0,
  },
  wrapCentered: {
    alignSelf: 'center',
  },
  surface: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    maxWidth: '100%',
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.md,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  surfaceBubble: {
    borderTopLeftRadius: 0,
    borderTopRightRadius: radii.md,
    borderBottomRightRadius: radii.md,
    borderBottomLeftRadius: radii.md,
  },
  bubbleTail: {
    position: 'absolute',
    left: -6,
    top: '50%',
    marginTop: -5,
    width: 0,
    height: 0,
    borderTopWidth: 5,
    borderBottomWidth: 5,
    borderRightWidth: 6,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
    borderRightColor: colors.input,
  },
  bubbleTailBorder: {
    position: 'absolute',
    left: -7,
    top: '50%',
    marginTop: -6,
    width: 0,
    height: 0,
    borderTopWidth: 6,
    borderBottomWidth: 6,
    borderRightWidth: 7,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
    borderRightColor: colors.divider,
  },
  fieldSurface: {
    width: '100%',
    height: minTouchTarget + spacing.sm,
    padding: spacing.sm,
    borderRadius: radii.md,
  },
  surfaceCompact: {
    minHeight: 28,
    paddingHorizontal: spacing.xs,
    paddingVertical: 2,
  },
  surfaceFocused: {
    borderColor: colors.accent,
  },
  surfaceActionsSpace: {
    paddingRight: spacing.xs + minTouchTarget * 2,
  },
  statusPressable: {
    flexShrink: 1,
    minWidth: 0,
    justifyContent: 'center',
  },
  statusText: {
    flexShrink: 1,
  },
  editorHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: minTouchTarget,
  },
  headerControls: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  pickerSlot: {
    width: 36,
    height: 36,
  },
  fieldSlot: {
    width: '100%',
    height: minTouchTarget * 2 + spacing.sm + spacing.xs,
    gap: spacing.xs,
  },
  inputSurface: {
    justifyContent: 'flex-start',
    paddingHorizontal: 0,
    paddingVertical: 0,
  },
  counterSlot: {
    minWidth: 36,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
  },
  input: {
    flex: 1,
    minWidth: 0,
    minHeight: 0,
    paddingHorizontal: spacing.sm,
    color: colors.textPrimary,
    fontSize: 14,
    borderWidth: 0,
    outlineWidth: 0,
    outlineColor: 'transparent',
    ...noNativeFocusRing,
  },
  inputBox: {
    flex: 1,
    minWidth: 0,
    position: 'relative',
  },
  placeholder: {
    left: spacing.sm,
    right: spacing.sm,
    top: 0,
    fontSize: 14,
  },
  counter: {
    alignSelf: 'flex-end',
    color: colors.textMuted,
  },
  editorActions: {
    flexDirection: 'row',
    alignItems: 'center',
    alignSelf: 'stretch',
    gap: spacing.xs,
  },
  textAction: {
    minHeight: minTouchTarget,
    justifyContent: 'center',
    paddingHorizontal: spacing.xs,
  },
  saveLabel: {
    color: colors.accent,
    fontWeight: '600',
  },
  actions: {
    position: 'absolute',
    right: spacing.xs,
    top: 0,
    bottom: 0,
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.input,
  },
  iconAction: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
});
