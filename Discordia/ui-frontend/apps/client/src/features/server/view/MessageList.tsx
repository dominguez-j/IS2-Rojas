import {useSlidingWindowAnchor} from '../../../shared/hooks/useSlidingWindowAnchor';
import {
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
  CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
} from '../../../shared/cache/channelMessageLimits';
import {useCallback, useEffect, useLayoutEffect, useRef, useState} from 'react';
import {
  ActivityIndicator,
  FlatList,
  Pressable,
  StyleSheet,
  TextInput,
  View,
  Platform,
} from 'react-native';
import type {ReactElement} from 'react';
import type {NativeScrollEvent, NativeSyntheticEvent} from 'react-native';

import {
  Avatar,
  EmojiPickerButton,
  Icon,
  ScrollIndicator,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
  useScrollIndicator,
} from '@discordia/design-system';

import {MAX_MESSAGE_LENGTH} from '../model/MessageDraft';
import {withSelfMentions} from '../model/MessageMentions';
import type {ChatMessage, Channel} from '../model/ServerModel';
import {MESSAGE_ACTIONS_SIZE, MessageActionsMenu} from './MessageActionsMenu';
import type {ServerEmoji} from '../../serverEmojis/model/ServerEmojiModel';
import {decodeEmojiTokens} from '../../serverEmojis/model/ServerEmojiModel';
import {MessageText} from '../../serverEmojis/view/MessageText';
import {
  MessageAttachmentLink,
  type DownloadAttachment,
} from '../../../shared/attachments/MessageAttachmentLink';

const NO_EMOJIS: readonly ServerEmoji[] = [];

type MessageActions = {
  /**
   * Recibe el texto nuevo ya recortado. Si devuelve `false` la edición queda
   * abierta para reintentar (el motivo lo muestra quien la guardó).
   */
  onEdit: (message: ChatMessage, text: string) => Promise<boolean> | void;
  onDelete: (message: ChatMessage) => void;
  onReact?: (message: ChatMessage, emoji: string) => void;
  /** Reportar un mensaje ajeno; ausente en conversaciones directas. */
  onReport?: (message: ChatMessage) => void;
};

/** Alto del encabezado del mensaje (nombre + hora) y de cada línea de texto. */
const MESSAGE_HEADER_HEIGHT = 18;
const MESSAGE_LINE_HEIGHT = 22;
/** Ventana para agrupar mensajes consecutivos del mismo autor. */
const GROUPING_WINDOW_MS = 60_000;

/** Ventana para acumular los avisos de altura de la virtualización. */
const PREPEND_SETTLE_MS = 150;

export function MessageList({
  channel,
  messages,
  currentUserPhoto,
  currentUserCrop,
  currentUserName,
  currentUserInitials,
  currentUsername,
  currentUserRoleNames = [],
  emptyContent,
  highlightedMessageId = null,
  jumpingToMessage = false,
  hasOlder = false,
  loadingOlder = false,
  loadingHistory = false,
  onLoadOlder,
  hasNewer = false,
  loadingNewer = false,
  onLoadNewer,
  onJumpToLatest,
  windowOffset = 0,
  onAuthorPress,
  onMessageActions,
  onDownloadAttachment,
  canManageMessages,
  canReact = false,
  mentionAliases,
  customEmojis = NO_EMOJIS,
}: {
  channel: Channel | null;
  messages: ChatMessage[];
  currentUserPhoto?: string | null;
  currentUserCrop?: ChatMessage['authorCrop'];
  currentUserName?: string;
  currentUserInitials?: string;
  /** Username canónico, para detectar menciones directas. */
  currentUsername?: string | null;
  /** Roles del usuario en el servidor activo, para detectar menciones a roles. */
  currentUserRoleNames?: readonly string[];
  /** Alias por username para mostrar las menciones de usuario con su nombre visible. */
  mentionAliases?: Readonly<Record<string, string>>;
  emptyContent?: ReactElement | null;
  /** Mensaje buscado: se resalta y se deja centrado después de cargar la página. */
  highlightedMessageId?: string | null;
  /**
   * Se está cargando la página del mensaje buscado. Mientras tanto la lista sigue mostrando lo
   * anterior, así que se avisa con un indicador (en mobile el salto se notaba todavía menos).
   */
  jumpingToMessage?: boolean;
  /** Hay una página anterior disponible (`nextBefore`). */
  hasOlder?: boolean;
  loadingOlder?: boolean;
  loadingHistory?: boolean;
  onLoadOlder?: () => void;
  /** Hay mensajes más nuevos fuera de la página cargada. */
  hasNewer?: boolean;
  loadingNewer?: boolean;
  onLoadNewer?: () => void;
  onJumpToLatest?: () => void;
  windowOffset?: number;
  /** Al tocar el nombre del autor. Los mensajes propios no lo disparan. */
  onAuthorPress?: (message: ChatMessage) => void;
  /** Editar es solo para propios; eliminar también con `manage_messages`. */
  onMessageActions?: MessageActions;
  onDownloadAttachment?: DownloadAttachment;
  /** El usuario puede borrar mensajes ajenos (`manage_messages` o propietario). */
  canManageMessages?: boolean;
  /** Habilita el selector y los chips interactivos de reacciones. */
  canReact?: boolean;
  /** Emojis del servidor para mostrar los `<:nombre:id>` del texto como imagen. */
  customEmojis?: readonly ServerEmoji[];
}) {
  const scroll = useScrollIndicator();
  const canRequestOlder = Boolean(hasOlder && onLoadOlder);
  const waitingForHistory = loadingHistory && !canRequestOlder;
  const listRef = useRef<FlatList<ChatMessage>>(null);
  const [hoveredMessageId, setHoveredMessageId] = useState<string | null>(null);
  const [openActionsId, setOpenActionsId] = useState<string | null>(null);
  // Mobile no tiene hover: las acciones de un mensaje aparecen al mantenerlo apretado y quedan
  // visibles hasta tocar otro, en vez de mostrarse los tres puntos en todos los mensajes.
  const [revealedActionsId, setRevealedActionsId] = useState<string | null>(
    null,
  );
  const [menuOpenId, setMenuOpenId] = useState<string | null>(null);
  const [editingMessageId, setEditingMessageId] = useState<string | null>(null);
  const [editText, setEditText] = useState('');
  const [savingEdit, setSavingEdit] = useState(false);

  // Auto-scroll: solo se baja al final cuando cambia el último mensaje (carga
  // inicial, envío propio o mensaje en vivo). Al prependear una página vieja se
  // ancla el mensaje que el usuario estaba viendo: los nuevos quedan arriba y
  // se acumula su altura en el offset para poder subir sin perder el lugar.
  const previousFirstId = useRef<string | null>(null);
  const previousLastId = useRef<string | null>(null);
  const previousCount = useRef(0);
  const shouldScrollToEnd = useRef(false);
  // Sigue el final durante las mediciones progresivas y la carga de TNs.
  // Una interacción de scroll del usuario libera ese anclaje.
  const followEnd = useRef(true);
  const pendingPrepend = useRef(false);
  const prependTargetOffset = useRef(0);
  const prependSettleTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const animateScroll = useRef(false);
  const lastContentHeight = useRef<number | null>(null);
  const scrollOffset = useRef(0);
  const viewportHeight = useRef(0);
  const jumpingToLatest = useRef(false);
  const focusRetryAttempts = useRef(0);
  const focusRetryTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const lastScrolledHighlight = useRef<string | null>(null);
  const firstMessageId = messages[0]?.id ?? null;
  const lastMessageId = messages[messages.length - 1]?.id ?? null;
  const lastMessageIsOwn =
    messages[messages.length - 1]?.isCurrentUser === true;

  // La virtualización puede avisar la altura nueva en varios pasos: el ancla se
  // da por estabilizada recién cuando pasa un rato sin otro aviso.
  const clearPrependSettle = useCallback(() => {
    if (prependSettleTimer.current !== null) {
      clearTimeout(prependSettleTimer.current);
      prependSettleTimer.current = null;
    }
  }, []);

  const stopFollowingEnd = useCallback(() => {
    followEnd.current = false;
    shouldScrollToEnd.current = false;
    pendingPrepend.current = false;
    clearPrependSettle();
  }, [clearPrependSettle]);

  const scrollTo = useCallback(
    (offset: number) =>
      listRef.current?.scrollToOffset({offset, animated: false}),
    [],
  );
  const moveWindow = useCallback(
    async (direction: 'forward' | 'backward') => {
      stopFollowingEnd();
      if (direction === 'backward') await onLoadOlder?.();
      else await onLoadNewer?.();
    },
    [onLoadOlder, onLoadNewer, stopFollowingEnd],
  );
  const windowAnchor = useSlidingWindowAnchor(
    messages.map(message => message.id),
    CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
    windowOffset,
    scrollOffset,
    scrollTo,
    moveWindow,
  );

  const schedulePrependSettle = useCallback(() => {
    clearPrependSettle();
    prependSettleTimer.current = setTimeout(() => {
      prependSettleTimer.current = null;
      pendingPrepend.current = false;
      scrollOffset.current = prependTargetOffset.current;
    }, PREPEND_SETTLE_MS);
  }, [clearPrependSettle]);

  useEffect(() => clearPrependSettle, [clearPrependSettle]);

  const clearFocusRetry = useCallback(() => {
    if (focusRetryTimer.current) {
      clearTimeout(focusRetryTimer.current);
      focusRetryTimer.current = null;
    }
    focusRetryAttempts.current = 0;
  }, []);

  useEffect(() => clearFocusRetry, [clearFocusRetry]);

  useEffect(() => {
    if (!highlightedMessageId) {
      lastScrolledHighlight.current = null;
      return;
    }
    if (lastScrolledHighlight.current === highlightedMessageId) return;
    const index = messages.findIndex(
      message => message.id === highlightedMessageId,
    );
    if (index < 0) return;
    lastScrolledHighlight.current = highlightedMessageId;
    clearFocusRetry();
    const timer = setTimeout(() => {
      // Si el buscado es el último, centrarlo puede dejar parte debajo del
      // viewport cuando la lista todavía no midió todas las filas: ir al final
      // garantiza que el mensaje más nuevo quede completamente visible.
      if (index >= messages.length - 1) {
        listRef.current?.scrollToEnd({animated: false});
      } else {
        listRef.current?.scrollToIndex({
          index,
          viewPosition: 0.5,
          animated: false,
        });
      }
    }, 0);
    return () => clearTimeout(timer);
  }, [clearFocusRetry, highlightedMessageId, messages]);

  // También en `useLayoutEffect`: el reset de canal debe correr antes que la
  // detección de prepend/último mensaje (ambas en la fase de layout).
  useLayoutEffect(() => {
    previousFirstId.current = null;
    previousLastId.current = null;
    previousCount.current = 0;
    shouldScrollToEnd.current = false;
    followEnd.current = true;
    pendingPrepend.current = false;
    animateScroll.current = false;
    // Conserva la última medición como estimación: dos canales de igual alto
    // pueden no disparar un nuevo onContentSizeChange al cambiar sus filas.
    scrollOffset.current = 0;
    jumpingToLatest.current = false;
    clearPrependSettle();
  }, [channel?.id, clearPrependSettle]);

  // `useLayoutEffect` corre antes de los avisos de tamaño (ResizeObserver en
  // web, evento nativo en mobile), así el prepend queda marcado a tiempo.
  useLayoutEffect(() => {
    if (!lastMessageId) {
      previousFirstId.current = null;
      previousLastId.current = null;
      previousCount.current = 0;
      return;
    }

    const lastChanged = previousLastId.current !== lastMessageId;
    const firstChanged = previousFirstId.current !== firstMessageId;
    const grew = messages.length > previousCount.current;

    const canFollowEnd =
      !hasNewer &&
      (!highlightedMessageId || highlightedMessageId === lastMessageId);
    if (!canFollowEnd) {
      followEnd.current = false;
      shouldScrollToEnd.current = false;
    }
    const jump = canFollowEnd && jumpingToLatest.current;
    if (
      jump ||
      (canFollowEnd &&
        lastChanged &&
        (previousLastId.current === null ||
          followEnd.current ||
          lastMessageIsOwn))
    ) {
      jumpingToLatest.current = false;
      animateScroll.current =
        previousCount.current > 0 &&
        messages.length === previousCount.current + 1;
      shouldScrollToEnd.current = true;
      followEnd.current = true;
      if (lastContentHeight.current !== null) {
        listRef.current?.scrollToOffset({
          offset: lastContentHeight.current,
          animated: false,
        });
      }
    } else if (firstChanged && grew && !onLoadNewer) {
      followEnd.current = false;
      pendingPrepend.current = true;
      prependTargetOffset.current = scrollOffset.current;
    }

    previousFirstId.current = firstMessageId;
    previousLastId.current = lastMessageId;
    previousCount.current = messages.length;
  }, [
    firstMessageId,
    lastMessageId,
    lastMessageIsOwn,
    channel?.id,
    messages.length,
    onLoadNewer,
    hasNewer,
    highlightedMessageId,
  ]);

  const handleScroll = (event: NativeSyntheticEvent<NativeScrollEvent>) => {
    const {contentOffset, contentSize, layoutMeasurement} = event.nativeEvent;
    const contentHeight =
      channel && contentSize?.height
        ? contentSize.height
        : (lastContentHeight.current ?? 0);
    const viewport =
      channel && layoutMeasurement?.height
        ? layoutMeasurement.height
        : viewportHeight.current;
    const distanceToEnd = contentHeight - viewport - contentOffset.y;
    const previousOffset = scrollOffset.current;
    scrollOffset.current = contentOffset.y;
    const reachedEnd =
      contentSize && layoutMeasurement
        ? contentSize.height - layoutMeasurement.height - contentOffset.y <= 1
        : distanceToEnd <= 1;
    if (
      !hasNewer &&
      !highlightedMessageId &&
      !followEnd.current &&
      contentOffset.y >= previousOffset &&
      reachedEnd
    ) {
      followEnd.current = true;
    }
    scroll.onScroll(event);
    if (onLoadNewer && !loadingOlder && !loadingNewer) {
      if (
        contentOffset.y < previousOffset &&
        contentOffset.y <= 48 &&
        hasOlder
      ) {
        if (channel) windowAnchor.request('backward');
        else onLoadOlder?.();
      } else if (
        contentOffset.y > previousOffset &&
        contentHeight > 0 &&
        distanceToEnd <= 48 &&
        hasNewer
      ) {
        if (channel) windowAnchor.request('forward');
        else onLoadNewer();
      }
    }
  };

  const handleContentSizeChange = (width: number, height: number) => {
    scroll.onContentSizeChange(width, height);

    if (
      shouldScrollToEnd.current ||
      (followEnd.current && !pendingPrepend.current)
    ) {
      const animated = shouldScrollToEnd.current && animateScroll.current;
      shouldScrollToEnd.current = false;
      pendingPrepend.current = false;
      lastContentHeight.current = height;
      listRef.current?.scrollToOffset({
        offset: height,
        animated,
      });
      return;
    }

    if (pendingPrepend.current) {
      const previousHeight = lastContentHeight.current;
      if (previousHeight !== null && height > previousHeight) {
        prependTargetOffset.current += height - previousHeight;
        listRef.current?.scrollToOffset({
          offset: prependTargetOffset.current,
          animated: false,
        });
      }
      lastContentHeight.current = height;
      schedulePrependSettle();
      return;
    }

    lastContentHeight.current = height;
  };

  const renderMessage = ({item, index}: {item: ChatMessage; index: number}) => {
    const isOwn = item.isCurrentUser;
    const isPending = item.pending === true;
    const isHovered = hoveredMessageId === item.id;
    const isHighlighted = highlightedMessageId === item.id;
    const isEditing = editingMessageId === item.id;
    const mentions = withSelfMentions(
      item.mentions,
      currentUsername,
      currentUserRoleNames,
    );
    const mentionsMe = mentions.some(mention => mention.self === true);
    // Reportar está disponible sobre mensajes ajenos y solo en canales de un
    // servidor (las conversaciones directas no pasan `onReport`).
    const canReportMessage = Boolean(onMessageActions?.onReport) && !isOwn;
    // El menú se muestra cuando la fila tiene al menos una acción: los propios
    // editar/eliminar, los ajenos reportar (y eliminar si `canManageMessages`).
    const showActions =
      Boolean(onMessageActions) &&
      !isEditing &&
      !isPending &&
      (canReact || isOwn || canManageMessages || canReportMessage);
    // Con puntero (web, o una tablet con mouse) el menú se revela con hover; en táctil, al
    // mantener apretado el mensaje.
    const actionsVisible =
      isHovered || revealedActionsId === item.id || openActionsId === item.id;
    // Mismo autor que el anterior: se omite avatar, nombre y hora (estilo
    // Discord). Los mensajes propios se agrupan entre sí aunque el temporal use
    // otro `authorId` que el real.
    const previous = messages[index - 1];
    const sameAuthor =
      previous?.authorId === item.authorId ||
      (previous?.isCurrentUser === true && item.isCurrentUser === true);
    const isGrouped =
      index > 0 && sameAuthor && isWithinGroupingWindow(previous, item);
    // El menú se centra en el bloque que arranca la fila: el encabezado
    // (nombre + hora) más la primera línea cuando el mensaje no está agrupado,
    // o solo la primera línea cuando sí lo está. Así no queda ni a la altura
    // del nombre (muy arriba) ni pegado al texto (muy abajo), y en los
    // agrupados entra completo en la fila en vez de cortarse.
    const messageHeadHeight =
      MESSAGE_LINE_HEIGHT + (isGrouped ? 0 : MESSAGE_HEADER_HEIGHT);
    const actionsSize = Math.min(MESSAGE_ACTIONS_SIZE, messageHeadHeight);
    const hasMenu = isOwn || canManageMessages || canReportMessage;
    const actionsWidth =
      actionsSize + (canReact && hasMenu ? minTouchTarget + spacing.xs : 0);
    const actionsTop = Math.max(0, (messageHeadHeight - actionsSize) / 2);

    const handleMouseEnter = () => setHoveredMessageId(item.id);
    const handleMouseLeave = () => setHoveredMessageId(null);

    const hoverProps =
      Platform.OS === 'web'
        ? {onMouseEnter: handleMouseEnter, onMouseLeave: handleMouseLeave}
        : {onHoverIn: handleMouseEnter, onHoverOut: handleMouseLeave};

    // Se edita con `:nombre:` en lugar del token; el ViewModel lo vuelve a codificar al guardar.
    const originalEditText = decodeEmojiTokens(item.text, customEmojis);
    const startEditing = () => {
      setEditText(originalEditText);
      setEditingMessageId(item.id);
    };

    const cancelEdit = () => {
      setEditingMessageId(null);
      setEditText('');
    };

    // Vacío o sin cambios no viaja al servidor: se cierra como al cancelar.
    const saveEdit = async () => {
      const newText = editText.trim();
      if (savingEdit) return;
      if (!newText || newText === originalEditText) {
        cancelEdit();
        return;
      }

      setSavingEdit(true);
      try {
        const saved = await onMessageActions!.onEdit(item, newText);
        if (saved !== false) cancelEdit();
      } finally {
        setSavingEdit(false);
      }
    };

    return (
      <Pressable
        key={item.id}
        ref={node => windowAnchor.setRow(item.id, node)}
        testID={`message-row-${item.id}`}
        style={({pressed}) => [
          styles.row,
          isGrouped && styles.rowGrouped,
          isPending && styles.rowPending,
          isHovered && styles.rowHover,
          mentionsMe && styles.rowMentioned,
          isHighlighted && styles.rowHighlighted,
          pressed && styles.rowPressed,
        ]}
        {...(Platform.OS !== 'web' && showActions
          ? {
              onLongPress: () => {
                setRevealedActionsId(item.id);
                if (hasMenu) setMenuOpenId(item.id);
              },
              onPress: () => {
                if (revealedActionsId && revealedActionsId !== item.id)
                  setRevealedActionsId(null);
              },
            }
          : {})}
        {...hoverProps}>
        {isGrouped ? (
          <View style={styles.avatarSpacer} />
        ) : item.authorAvatarLoading ? (
          <View
            testID={`message-avatar-loading-${item.id}`}
            accessibilityLabel={`Cargando avatar de ${item.authorName}`}
            accessibilityRole="progressbar"
            accessibilityState={{busy: true}}
            style={styles.avatarLoading}
          />
        ) : (
          <Avatar
            testID={`message-avatar-${item.id}`}
            crop={
              item.isCurrentUser && currentUserCrop !== undefined
                ? currentUserCrop
                : item.authorCrop
            }
            label={
              item.isCurrentUser
                ? (currentUserInitials ?? item.authorInitials)
                : item.authorInitials
            }
            color={item.authorColor}
            uri={
              item.isCurrentUser ? (currentUserPhoto ?? null) : item.authorPhoto
            }
            size={32}
          />
        )}
        <View
          style={[
            styles.body,
            showActions ? {paddingRight: actionsWidth + spacing.xs} : null,
          ]}>
          <View style={styles.rowHeader}>
            {!isGrouped && (
              <View style={styles.authorGroup}>
                {onAuthorPress && !item.isCurrentUser ? (
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel={`Ver perfil de ${item.authorName}`}
                    hitSlop={4}
                    style={({pressed}) =>
                      pressed ? styles.authorPressed : undefined
                    }
                    onPress={() => onAuthorPress(item)}>
                    <Text variant="body" style={styles.author}>
                      {item.authorName}
                    </Text>
                  </Pressable>
                ) : (
                  <Text variant="body" style={styles.author}>
                    {item.isCurrentUser
                      ? (currentUserName ?? item.authorName)
                      : item.authorName}
                  </Text>
                )}
                <Text variant="muted" style={styles.time}>
                  {item.time}
                </Text>
              </View>
            )}
          </View>
          {item.attachment ? (
            <MessageAttachmentLink
              key={item.attachment.uploadId}
              attachment={item.attachment}
              onDownload={onDownloadAttachment}
            />
          ) : null}
          {isEditing ? (
            <>
              <TextInput
                style={styles.editInput}
                value={editText}
                onChangeText={setEditText}
                accessibilityLabel="Texto del mensaje"
                testID={`message-edit-input-${item.id}`}
                editable={!savingEdit}
                maxLength={MAX_MESSAGE_LENGTH}
                // En native el teclado no tiene Enter/Esc: se guarda y cancela
                // con los botones de la fila.
                onKeyPress={e => {
                  if (Platform.OS !== 'web') return;
                  if (e.nativeEvent.key === 'Enter') {
                    e.preventDefault();
                    void saveEdit();
                  } else if (e.nativeEvent.key === 'Escape') {
                    cancelEdit();
                  }
                }}
                multiline
                numberOfLines={1}
                autoFocus
              />
              {Platform.OS === 'web' ? (
                <Text variant="hint" style={styles.editHint}>
                  Enter para guardar · Esc para cancelar
                </Text>
              ) : null}
            </>
          ) : item.text ? (
            <MessageText
              text={item.text}
              emojis={customEmojis}
              mentions={mentions}
              mentionAliases={mentionAliases}
              style={styles.messageText}
            />
          ) : null}
          {isPending ? (
            <Text variant="hint" style={styles.pendingLabel}>
              Enviando…
            </Text>
          ) : null}
          {item.editedAt && !isEditing && (
            <Text
              variant="hint"
              style={styles.editedLabel}
              accessibilityLabel={`Editado ${item.editedAt}`}>
              (editado)
            </Text>
          )}
          {!isEditing && (item.reactions?.length ?? 0) > 0 ? (
            <View style={styles.reactions}>
              {item.reactions!.map(reaction => (
                <Pressable
                  key={reaction.emoji}
                  accessibilityRole="button"
                  accessibilityLabel={`${reaction.emoji}: ${reaction.count} reacciones`}
                  accessibilityState={{
                    disabled: !canReact,
                    selected: reaction.reactedByMe,
                  }}
                  disabled={!canReact}
                  onPress={() =>
                    onMessageActions?.onReact?.(item, reaction.emoji)
                  }
                  style={({pressed}) => [
                    styles.reactionChip,
                    reaction.reactedByMe && styles.reactionChipSelected,
                    pressed && styles.reactionChipPressed,
                  ]}>
                  <Text variant="body" style={styles.reactionEmoji}>
                    {reaction.emoji}
                  </Text>
                  <Text variant="label" style={styles.reactionCount}>
                    {reaction.count}
                  </Text>
                </Pressable>
              ))}
            </View>
          ) : null}
        </View>
        {/*
          Las acciones cuelgan de la fila, no del encabezado: en mensajes
          agrupados el encabezado no tiene altura y el texto pinta por encima
          del menú (web), además de quedar fuera del área táctil (native).
        */}
        {showActions && (
          <View
            style={[
              styles.inlineActions,
              {
                top: actionsTop,
                maxWidth: actionsWidth,
                maxHeight: actionsSize,
                opacity: actionsVisible ? 1 : 0,
                pointerEvents: actionsVisible ? 'auto' : 'none',
              },
            ]}
            testID={`message-inline-actions-${item.id}`}>
            {canReact ? (
              <EmojiPickerButton
                accessibilityLabel={`Agregar reacción al mensaje de ${item.authorName}`}
                onSelect={emoji => onMessageActions?.onReact?.(item, emoji)}
                onOpenChange={open => setOpenActionsId(open ? item.id : null)}
                menuPlacement="top"
              />
            ) : null}
            {hasMenu ? (
              <MessageActionsMenu
                messageId={item.id}
                size={actionsSize}
                canEdit={!!isOwn}
                canDelete={!!isOwn || !!canManageMessages}
                canReport={canReportMessage}
                onEdit={startEditing}
                onDelete={() => onMessageActions!.onDelete(item)}
                onReport={() => onMessageActions!.onReport?.(item)}
                open={menuOpenId === item.id}
                onOpenChange={open => {
                  setMenuOpenId(open ? item.id : null);
                  setOpenActionsId(open ? item.id : null);
                }}
              />
            ) : null}
          </View>
        )}
        {isOwn && onMessageActions && isEditing && (
          <View
            style={styles.inlineActionsEdit}
            testID={`message-inline-actions-edit-${item.id}`}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Guardar edición"
              accessibilityState={{disabled: savingEdit}}
              disabled={savingEdit}
              hitSlop={8}
              style={({pressed}) => [
                styles.inlineActionButton,
                styles.inlineActionButtonPrimary,
                pressed && styles.inlineActionButtonPressed,
              ]}
              onPress={() => void saveEdit()}>
              <Icon
                name="checkCircle"
                color={colors.accentText}
                width={18}
                height={18}
              />
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Cancelar edición"
              accessibilityState={{disabled: savingEdit}}
              disabled={savingEdit}
              hitSlop={8}
              style={({pressed}) => [
                styles.inlineActionButton,
                pressed && styles.inlineActionButtonPressed,
              ]}
              onPress={cancelEdit}>
              <Icon
                name="close"
                color={colors.textMuted}
                width={18}
                height={18}
              />
            </Pressable>
          </View>
        )}
      </Pressable>
    );
  };

  return (
    <View
      style={styles.container}
      {...(Platform.OS === 'web'
        ? {
            onWheel: stopFollowingEnd,
            onKeyDown: (event: {key: string}) => {
              if (
                [
                  'ArrowUp',
                  'ArrowDown',
                  'PageUp',
                  'PageDown',
                  'Home',
                  'End',
                  ' ',
                ].includes(event.key)
              )
                stopFollowingEnd();
            },
          }
        : {})}>
      {jumpingToMessage ? (
        <View
          style={styles.jumpIndicator}
          pointerEvents="none"
          accessibilityRole="progressbar"
          accessibilityLabel="Yendo al mensaje"
          accessibilityLiveRegion="polite"
          testID="message-jump-indicator">
          <ActivityIndicator size="small" color={colors.accent} />
          <Text variant="muted" style={styles.jumpIndicatorText}>
            Yendo al mensaje…
          </Text>
        </View>
      ) : null}
      {hasNewer && onJumpToLatest ? (
        <View style={styles.newerBanner} testID="message-newer-banner">
          <Text variant="muted" style={styles.newerBannerText}>
            Estás viendo mensajes anteriores.
          </Text>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Ir a los mensajes más recientes"
            testID="jump-to-latest-messages"
            onPress={() => {
              jumpingToLatest.current = true;
              onJumpToLatest();
            }}
            style={({pressed}) => [
              styles.newerBannerButton,
              pressed && styles.loadOlderPressed,
            ]}>
            <Text variant="link">Ir a los más recientes</Text>
          </Pressable>
        </View>
      ) : null}
      {loadingOlder ? (
        <View
          style={styles.loadingOlderBanner}
          testID="message-loading-older"
          pointerEvents="none">
          <ActivityIndicator color={colors.accent} size="small" />
          <Text variant="muted" style={styles.loadingOlderText}>
            Buscando mensajes anteriores…
          </Text>
        </View>
      ) : null}
      <FlatList
        testID="message-list"
        style={styles.list}
        contentContainerStyle={styles.content}
        data={messages}
        keyExtractor={item => item.id}
        initialNumToRender={CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE}
        maxToRenderPerBatch={CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE}
        showsVerticalScrollIndicator={false}
        scrollEventThrottle={16}
        ref={listRef}
        bounces={!loadingOlder}
        overScrollMode={loadingOlder ? 'never' : 'auto'}
        onLayout={event => {
          viewportHeight.current = event.nativeEvent.layout.height;
          scroll.onViewportLayout(event);
          if (followEnd.current && lastContentHeight.current !== null) {
            listRef.current?.scrollToOffset({
              offset: lastContentHeight.current,
              animated: false,
            });
          }
        }}
        onScrollBeginDrag={stopFollowingEnd}
        onTouchStart={stopFollowingEnd}
        onContentSizeChange={handleContentSizeChange}
        onScroll={handleScroll}
        onScrollToIndexFailed={info => {
          // La lista virtualiza: si el mensaje buscado todavía no se midió,
          // hay que acercarse con una estimación y reintentar unas cuantas
          // veces hasta que la fila exista y el scroll exacto funcione.
          if (focusRetryAttempts.current >= 5) return;
          focusRetryAttempts.current += 1;
          const contentHeight = lastContentHeight.current ?? 0;
          const averageHeight =
            contentHeight > 0 && messages.length > 0
              ? contentHeight / messages.length
              : info.averageItemLength;
          listRef.current?.scrollToOffset({
            offset: Math.max(
              0,
              averageHeight * info.index - viewportHeight.current * 0.35,
            ),
            animated: false,
          });
          if (focusRetryTimer.current) {
            clearTimeout(focusRetryTimer.current);
          }
          focusRetryTimer.current = setTimeout(() => {
            focusRetryTimer.current = null;
            listRef.current?.scrollToIndex({
              index: info.index,
              viewPosition: 0.5,
              animated: false,
            });
          }, 100 * focusRetryAttempts.current);
        }}
        ListHeaderComponent={
          <View style={styles.listHeader}>
            {loadingHistory || (hasOlder && onLoadOlder) ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Cargar mensajes anteriores"
                accessibilityState={{
                  disabled: loadingOlder || waitingForHistory,
                }}
                testID={
                  waitingForHistory
                    ? 'message-history-loading'
                    : 'load-older-messages'
                }
                disabled={loadingOlder || waitingForHistory}
                onPress={() =>
                  onLoadNewer
                    ? windowAnchor.request('backward')
                    : onLoadOlder?.()
                }
                style={({pressed}) => [
                  styles.loadOlderButton,
                  pressed && styles.loadOlderPressed,
                ]}>
                <Text
                  variant="muted"
                  style={styles.loadOlderText}
                  accessibilityLiveRegion="polite">
                  {loadingOlder || waitingForHistory
                    ? 'Cargando...'
                    : 'Cargar mensajes anteriores'}
                </Text>
              </Pressable>
            ) : channel ? (
              <View style={styles.intro}>
                <Text variant="title">#{channel.name}</Text>
                <Text variant="muted">
                  Este es el comienzo del canal #{channel.name}.
                </Text>
              </View>
            ) : null}
          </View>
        }
        ListFooterComponent={
          hasNewer && onLoadNewer ? (
            <Pressable
              testID="load-newer-messages"
              accessibilityRole="button"
              accessibilityLabel="Cargar mensajes recientes"
              disabled={loadingNewer}
              style={styles.loadOlderButton}
              onPress={() => windowAnchor.request('forward')}>
              <Text variant="muted" style={styles.loadOlderText}>
                {loadingNewer ? 'Cargando...' : 'Cargar mensajes recientes'}
              </Text>
            </Pressable>
          ) : null
        }
        ListEmptyComponent={emptyContent ?? null}
        renderItem={renderMessage}
      />
      <ScrollIndicator
        trackHeight={scroll.trackHeight}
        thumbFraction={scroll.thumbFraction}
        thumbOffset={scroll.thumbOffset}
        testID="message-list-scroll-indicator"
        onLayoutTrack={scroll.onLayout}
        onThumbDrag={offset => {
          stopFollowingEnd();
          listRef.current?.scrollToOffset({offset, animated: false});
        }}
      />
    </View>
  );
}

/** Dos mensajes del mismo autor se agrupan solo si están dentro de la ventana. */
function isWithinGroupingWindow(
  previous: ChatMessage | undefined,
  current: ChatMessage,
): boolean {
  if (!previous) return false;
  if (previous.timestamp === undefined || current.timestamp === undefined) {
    return true;
  }
  const difference = current.timestamp - previous.timestamp;
  return difference >= 0 && difference <= GROUPING_WINDOW_MS;
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    minHeight: 0,
    position: 'relative',
  },
  list: {
    flex: 1,
  },
  content: {
    flexGrow: 1,
    padding: spacing.md,
    gap: spacing.sm,
  },
  listHeader: {
    gap: spacing.sm,
  },
  jumpIndicator: {
    position: 'absolute',
    top: spacing.sm,
    alignSelf: 'center',
    zIndex: 2,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
    borderRadius: radii.md,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.divider,
    backgroundColor: colors.card,
  },
  jumpIndicatorText: {
    fontSize: 12,
  },
  newerBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
    backgroundColor: colors.successSurface,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  newerBannerText: {
    flexShrink: 1,
    fontSize: 12,
  },
  newerBannerButton: {
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
  },
  loadingOlderBanner: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    zIndex: 3,
    elevation: 3,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.sm,
    backgroundColor: colors.card,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  loadingOlderText: {
    fontSize: 12,
  },
  loadOlderButton: {
    alignSelf: 'center',
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: radii.sm,
  },
  loadOlderPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  loadOlderText: {
    fontWeight: '600',
  },
  intro: {
    gap: spacing.xs,
    marginBottom: spacing.md,
  },
  row: {
    flexDirection: 'row',
    gap: spacing.sm,
    paddingVertical: 0,
    borderRadius: radii.sm,
    alignItems: 'flex-start',
  },
  rowGrouped: {
    // Mensajes consecutivos del mismo autor: más juntos, sin avatar ni nombre.
    marginTop: -spacing.xs,
  },
  avatarLoading: {
    width: 32,
    height: 32,
    borderRadius: 16,
    backgroundColor: colors.divider,
  },
  avatarSpacer: {
    width: 32,
  },
  rowHover: {
    backgroundColor: colors.iconButtonHover,
  },
  rowMentioned: {
    backgroundColor: colors.dangerSurface,
    borderLeftWidth: 2,
    borderLeftColor: colors.danger,
    paddingLeft: spacing.xs,
  },
  rowHighlighted: {
    backgroundColor: colors.successSurface,
    borderLeftWidth: 2,
    borderLeftColor: colors.accent,
    paddingLeft: spacing.xs,
  },
  rowPending: {
    opacity: 0.65,
  },
  rowPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  rowHeader: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between',
    flex: 1,
    gap: spacing.sm,
  },
  authorGroup: {
    flexDirection: 'row',
    alignItems: 'baseline',
    gap: spacing.xs,
  },
  author: {
    fontWeight: '700',
    fontSize: 14,
    lineHeight: 18,
  },
  time: {
    flexShrink: 0,
    fontSize: 12,
  },
  authorPressed: {
    opacity: 0.7,
  },
  body: {
    flex: 1,
    minWidth: 0,
    gap: 0,
    paddingTop: 0,
  },
  messageText: {
    fontSize: 16,
    lineHeight: 22,
  },
  inlineActions: {
    // Superpuestas a la fila: no reservan altura cuando el mensaje está agrupado.
    // `top` lo calcula `renderMessage` según la altura real de la fila.
    position: 'absolute',
    right: 0,
    // Por encima del texto: en web todo View es `position: relative` con zIndex 0
    // y, sin esto, el texto (posterior en el DOM) tapa al menú.
    zIndex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  inlineActionsEdit: {
    flexShrink: 0,
    alignSelf: 'flex-start',
    zIndex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  inlineActionButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  inlineActionButtonPrimary: {
    backgroundColor: colors.accent,
  },
  inlineActionButtonPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  editInput: {
    fontSize: 16,
    lineHeight: 22,
    minHeight: 22,
    color: colors.textPrimary,
    backgroundColor: 'transparent',
    borderWidth: 0,
    borderRadius: 0,
    padding: 0,
    margin: 0,
  },
  editHint: {
    marginTop: spacing.xs,
  },
  editedLabel: {
    marginLeft: 4,
  },
  pendingLabel: {
    marginLeft: 4,
  },
  reactions: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
    marginTop: spacing.xs,
  },
  reactionChip: {
    minHeight: 28,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.input,
  },
  reactionChipSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.iconButtonPress,
  },
  reactionChipPressed: {
    opacity: 0.75,
  },
  reactionEmoji: {
    fontSize: 16,
  },
  reactionCount: {
    color: colors.textMuted,
  },
});
