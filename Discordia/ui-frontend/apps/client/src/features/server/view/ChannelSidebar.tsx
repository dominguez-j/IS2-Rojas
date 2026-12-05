import {useSlidingWindowAnchor} from '../../../shared/hooks/useSlidingWindowAnchor';
import type {
  WindowDirection,
  WindowSnapshot,
} from '../../../shared/cache/SlidingWindow';
import {
  CHANNEL_WINDOW_LIMITS,
  type DirectoryChannel,
  type DirectoryMeta,
} from '../model/ChannelDirectory';
import {useProfile} from '../../../shared/profile/ProfileProvider';
import {useCallback, useRef, useState, type ComponentProps} from 'react';
import {
  Pressable,
  StyleSheet,
  TouchableOpacity,
  View,
  Platform,
} from 'react-native';

import {useOpenPushMute} from '../../push/view/PushMuteProvider';
import type {ScrollView} from 'react-native';
import Animated, {useAnimatedStyle} from 'react-native-reanimated';

import {
  Icon,
  CustomScroll,
  Popover,
  Text,
  UserFooter,
  colors,
  fontWeights,
  minTouchTarget,
  radii,
  spacing,
  shadows,
} from '@discordia/design-system';

import {formatMentionCount, mentionCountLabel} from '../model/MessageMentions';
import type {ServerDetail} from '../model/ServerModel';
import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from '../model/ChannelLayout';
import {DEFAULT_CHANNEL_CATEGORY_ID} from '../model/ChannelLayout';
import {ChannelIcon} from '../../../shared/components/ChannelIcon';
import {DragDropSurface} from './DragDropSurface';
import {ChannelDragProvider, useChannelDrag} from './ChannelDragProvider';
import {VoiceChannelParticipants} from '../../voice/view/VoiceChannelParticipants';
import {VoiceConnectedBar} from '../../voice/view/VoiceConnectedBar';
import {useVoiceParticipants} from '../../voice/viewmodel/useVoiceParticipants';

const EMPTY_COLLAPSED_CATEGORIES: ReadonlySet<string> = new Set();

/**
 * Si las acciones de fila (editar/eliminar, y el "+" de la categoría) se ven.
 *
 * El reveal por hover es un lujo de web con mouse: en táctil no hay hover, así
 * que gateearlas por hover las vuelve inalcanzables en mobile. Solo se ocultan
 * cuando hay mouse de verdad (web, no compacto) y la fila no está bajo el
 * puntero. `compact` fuerza visibles porque en ese layout conviven con el
 * contenido de la columna.
 */
function rowActionsVisible(compact: boolean, hovered: boolean): boolean {
  return compact || Platform.OS !== 'web' || hovered;
}

/**
 * Lado del botón de acción de fila en compacto. En móvil la fila tiene que
 * alojar dos de estos y el nombre del canal al mismo tiempo, así que bajan de
 * `minTouchTarget`; los `hitSlop` de cada botón compensan para que el área
 * táctil siga siendo de 44.
 */
export const COMPACT_ACTION_SIZE = 32;

/** `hitSlop` que devuelve la caja chica a los 44px de área táctil. */
export const COMPACT_ACTION_HIT_SLOP =
  (minTouchTarget - COMPACT_ACTION_SIZE) / 2;

/**
 * Preview que sigue al dedo durante el arrastre nativo. Vive dentro de la
 * columna del sidebar para dibujarse por encima de la lista sin depender del
 * z-index entre categorías anidadas.
 */
function ChannelDragPreview() {
  const drag = useChannelDrag();
  const translation = drag?.translation;
  const animatedStyle = useAnimatedStyle(() => ({
    transform: [{translateY: translation ? translation.value : 0}],
  }));

  if (!drag?.floating) return null;

  return (
    <Animated.View
      pointerEvents="none"
      testID="channel-drag-preview"
      style={[styles.floatingPreview, {top: drag.floating.top}, animatedStyle]}>
      {drag.floating.content}
    </Animated.View>
  );
}

export function ChannelSidebar({
  server,
  activeChannelId,
  onSelectChannel,
  onCreateChannel,
  onCreateCategory,
  onServerSettings,
  onInviteToServer,
  onLeaveServer,
  onMarkServerRead,
  onEditCategory,
  onDeleteCategory,
  onOpenChannelSettings,
  onLogout,
  compact = false,
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
  onOpenVoiceChannel,
  onOpenVoiceConversation,
  dragAndDropEnabled = false,
  onMoveChannel,
  onMoveCategory,
  onReorderingChange,
  channelWindow,
  loadingChannels = false,
  onChannelWindow,
}: {
  server: ServerDetail | null;
  channelWindow?: WindowSnapshot<DirectoryChannel, DirectoryMeta> | null;
  loadingChannels?: boolean;
  onChannelWindow?: (direction: WindowDirection) => Promise<void>;
  activeChannelId: string | null;
  onSelectChannel: (channelId: string) => void;
  onCreateChannel?: (categoryId?: string) => void;
  onCreateCategory?: () => void;
  onServerSettings?: () => void;
  onInviteToServer?: (server: ServerDetail) => void;
  onLeaveServer?: (server: ServerDetail) => void;
  onMarkServerRead?: (serverId: string) => void;
  onEditCategory?: (category: {id: string; name: string}) => void;
  /** `channelCount` lo usa la confirmación para aclarar cuántos canales caen. */
  onDeleteCategory?: (category: {
    id: string;
    name: string;
    channelCount: number;
  }) => void;
  onOpenChannelSettings?: (channel: {
    id: string;
    name: string;
    kind: string;
  }) => void;
  onLogout: () => void;
  compact?: boolean;
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
  onOpenVoiceChannel?: (serverId: string, channelId: string) => void;
  /** Vuelve a la conversación de una llamada privada desde la franja de voz. */
  onOpenVoiceConversation?: (conversationId: string) => void;
  dragAndDropEnabled?: boolean;
  onMoveChannel?: (
    channelId: string,
    targetCategoryId: string,
    targetIndex?: number,
  ) => void;
  onMoveCategory?: (
    sourceCategoryId: string,
    targetCategoryId: string,
    position: CategoryDropPosition,
  ) => void;
  onReorderingChange?: (reordering: boolean) => void;
}) {
  const {compactProfile, fullProfile} = useProfile();
  const [collapsedCategoriesByServer, setCollapsedCategoriesByServer] =
    useState<Record<string, Set<string>>>({});
  const openPushMute = useOpenPushMute();
  const [actionsOpen, setActionsOpen] = useState(false);
  const [hoveredCategoryId, setHoveredCategoryId] = useState<string | null>(
    null,
  );
  const [hoveredChannelId, setHoveredChannelId] = useState<string | null>(null);
  const actionsAnchorRef = useRef<View>(null);
  const collapsedCategories = server
    ? (collapsedCategoriesByServer[server.id] ?? EMPTY_COLLAPSED_CATEGORIES)
    : EMPTY_COLLAPSED_CATEGORIES;
  const canMarkRead =
    !!onMarkServerRead &&
    !!server?.categories.some(category =>
      category.channels.some(
        channel => channel.hasUnread || channel.hasMention,
      ),
    );
  const hasVoiceChannels = server?.categories.some(category =>
    category.channels.some(channel => channel.kind === 'voice'),
  );
  const voiceParticipants = useVoiceParticipants(
    server && hasVoiceChannels ? server.id : null,
  );

  const [dragging, setDragging] = useState(false);
  const columnRef = useRef<View>(null);
  const scrollRef = useRef<ScrollView>(null);
  const viewportRef = useRef<View>(null);
  const contentOffsetRef = useRef(0);
  const contentHeightRef = useRef(0);
  const viewportHeightRef = useRef(0);
  const channelIds = channelWindow?.items.map(row => row.channel.id) ?? [];
  const scrollTo = useCallback(
    (y: number) => scrollRef.current?.scrollTo({y, animated: false}),
    [],
  );
  const anchor = useSlidingWindowAnchor(
    channelIds,
    CHANNEL_WINDOW_LIMITS.WINDOW_BATCH_SLIDE,
    channelWindow?.offset ?? 0,
    contentOffsetRef,
    scrollTo,
    onChannelWindow,
  );
  const hasNextWindow =
    !!channelWindow &&
    channelWindow.offset + channelWindow.items.length < channelWindow.total;
  const hasPreviousWindow = !!channelWindow && channelWindow.offset > 0;
  const handleReorderingChange = useCallback(
    (next: boolean) => {
      setDragging(next);
      onReorderingChange?.(next);
    },
    [onReorderingChange],
  );

  const toggleCategory = (categoryId: string) => {
    if (!server) return;
    setCollapsedCategoriesByServer(current => {
      const next = new Set(current[server.id] ?? EMPTY_COLLAPSED_CATEGORIES);
      if (next.has(categoryId)) {
        next.delete(categoryId);
      } else {
        next.add(categoryId);
      }
      return {...current, [server.id]: next};
    });
  };

  const handleDrop = (
    item: ChannelLayoutDragItem,
    target: ChannelLayoutDragItem,
    position: CategoryDropPosition,
  ) => {
    if (item.type === 'channel' && target.type === 'category') {
      onMoveChannel?.(
        item.id,
        target.id,
        target.id === DEFAULT_CHANNEL_CATEGORY_ID ? 0 : undefined,
      );
    } else if (item.type === 'channel' && target.type === 'channel') {
      const category = server?.categories.find(category =>
        category.channels.some(channel => channel.id === target.id),
      );
      const targetChannel = category?.channels.find(
        channel => channel.id === target.id,
      );
      if (category && targetChannel) {
        onMoveChannel?.(
          item.id,
          category.id,
          targetChannel.index + (position === 'after' ? 1 : 0),
        );
      }
    } else if (item.type === 'category' && target.type === 'category') {
      onMoveCategory?.(item.id, target.id, position);
    }
  };

  const handleKeyboardMove = (item: ChannelLayoutDragItem, offset: -1 | 1) => {
    if (!server) return;
    const orderedCategories = (
      channelWindow?.meta?.categories.map(header => ({
        ...header,
        totalCount: header.count,
        channels:
          server.categories.find(category => category.id === header.id)
            ?.channels ?? [],
      })) ?? server.categories
    )
      .slice()
      .sort((a, b) => a.index - b.index);
    if (item.type === 'category') {
      if (item.id === DEFAULT_CHANNEL_CATEGORY_ID) return;
      const index = orderedCategories.findIndex(
        category => category.id === item.id,
      );
      const target = orderedCategories[index + offset];
      if (target) {
        onMoveCategory?.(item.id, target.id, offset < 0 ? 'before' : 'after');
      }
      return;
    }

    const categoryIndex = orderedCategories.findIndex(category =>
      category.channels.some(channel => channel.id === item.id),
    );
    const category = orderedCategories[categoryIndex];
    const channel = category?.channels.find(channel => channel.id === item.id);
    if (!category || !channel) return;

    const orderedChannels = [...category.channels].sort(
      (a, b) => a.index - b.index,
    );
    const targetChannel = orderedChannels.find(
      candidate => candidate.index === channel.index + offset,
    );
    if (targetChannel) {
      onMoveChannel?.(
        item.id,
        category.id,
        targetChannel.index + (offset > 0 ? 1 : 0),
      );
      return;
    }

    const destination = channel.index + offset;
    if (
      destination >= 0 &&
      destination < (category.totalCount ?? category.channels.length)
    ) {
      onMoveChannel?.(item.id, category.id, destination + (offset > 0 ? 1 : 0));
      return;
    }
    const adjacentCategory = orderedCategories[categoryIndex + offset];
    if (adjacentCategory) {
      onMoveChannel?.(
        item.id,
        adjacentCategory.id,
        offset < 0
          ? (adjacentCategory.totalCount ?? adjacentCategory.channels.length)
          : 0,
      );
    }
  };

  return (
    <ChannelDragProvider
      scrollRef={scrollRef}
      viewportRef={viewportRef}
      containerRef={columnRef}
      contentOffsetRef={contentOffsetRef}
      contentHeightRef={contentHeightRef}
      onDraggingChange={handleReorderingChange}>
      <View
        ref={columnRef}
        collapsable={false}
        style={[styles.column, compact ? styles.columnCompact : null]}>
        <View style={styles.header}>
          <Text variant="title" style={styles.headerText} numberOfLines={1}>
            {server?.name ?? 'Canales'}
          </Text>
          {server &&
          (openPushMute ||
            canMarkRead ||
            onInviteToServer ||
            onCreateChannel ||
            onCreateCategory ||
            onServerSettings ||
            onLeaveServer) ? (
            <View style={styles.headerActions}>
              <View ref={actionsAnchorRef} collapsable={false}>
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel={`Opciones de ${server.name}`}
                  accessibilityState={{expanded: actionsOpen}}
                  style={styles.addButton}
                  onPress={() => setActionsOpen(current => !current)}>
                  <View style={actionsOpen ? styles.chevronOpen : undefined}>
                    <Icon
                      name="expandMore"
                      color={colors.textMuted}
                      width={20}
                      height={20}
                    />
                  </View>
                </TouchableOpacity>
              </View>
            </View>
          ) : null}
        </View>

        {server ? (
          <Popover
            accessibilityLabel={`Cerrar opciones de ${server.name}`}
            anchorRef={actionsAnchorRef}
            onClose={() => setActionsOpen(false)}
            visible={actionsOpen}
            placement="bottom"
            alignment="right"
            testID="server-actions-popover">
            <View style={styles.actionsPanel} testID="server-actions-menu">
              {openPushMute ? (
                <Pressable
                  accessibilityRole="button"
                  style={styles.menuOption}
                  onPress={() => {
                    setActionsOpen(false);
                    openPushMute({
                      scope: 'server',
                      id: server.id,
                      label: server.name,
                    });
                  }}>
                  <Icon
                    name="volumeOff"
                    color={colors.textPrimary}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Notificaciones del servidor
                  </Text>
                </Pressable>
              ) : null}
              {canMarkRead ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Marcar como leído"
                  style={({pressed, hovered}) => [
                    styles.menuOption,
                    pressed && styles.menuOptionPressed,
                    hovered && styles.menuOptionHovered,
                  ]}
                  onPress={() => {
                    setActionsOpen(false);
                    onMarkServerRead?.(server.id);
                  }}>
                  <Icon
                    name="checkCircle"
                    color={colors.textPrimary}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Marcar como leído
                  </Text>
                </Pressable>
              ) : null}
              {onInviteToServer ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Invitar personas"
                  style={styles.menuOption}
                  onPress={() => {
                    setActionsOpen(false);
                    onInviteToServer(server);
                  }}>
                  <Icon
                    name="personAdd"
                    color={colors.accent}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Invitar personas
                  </Text>
                </Pressable>
              ) : null}
              {onCreateChannel ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Crear canal"
                  style={({pressed, hovered}) => [
                    styles.menuOption,
                    pressed && styles.menuOptionPressed,
                    hovered && styles.menuOptionHovered,
                  ]}
                  onPress={() => {
                    setActionsOpen(false);
                    onCreateChannel();
                  }}>
                  <Icon
                    name="add"
                    color={colors.textPrimary}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Crear canal
                  </Text>
                </Pressable>
              ) : null}
              {onCreateCategory ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Crear categoría"
                  style={({pressed, hovered}) => [
                    styles.menuOption,
                    pressed && styles.menuOptionPressed,
                    hovered && styles.menuOptionHovered,
                  ]}
                  onPress={() => {
                    setActionsOpen(false);
                    onCreateCategory();
                  }}>
                  <Icon
                    name="category"
                    color={colors.textPrimary}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Crear categoría
                  </Text>
                </Pressable>
              ) : null}
              {onServerSettings ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Ajustes del servidor"
                  style={({pressed, hovered}) => [
                    styles.menuOption,
                    pressed && styles.menuOptionPressed,
                    hovered && styles.menuOptionHovered,
                  ]}
                  onPress={() => {
                    setActionsOpen(false);
                    onServerSettings();
                  }}>
                  <Icon
                    name="category"
                    color={colors.textPrimary}
                    width={18}
                    height={18}
                  />
                  <Text variant="body" style={styles.menuOptionText}>
                    Ajustes del servidor
                  </Text>
                </Pressable>
              ) : null}
              {onLeaveServer ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Abandonar servidor"
                  style={({pressed, hovered}) => [
                    styles.menuOption,
                    pressed && styles.menuOptionPressed,
                    hovered && styles.menuOptionHovered,
                  ]}
                  onPress={() => {
                    setActionsOpen(false);
                    onLeaveServer(server);
                  }}>
                  <Icon
                    name="logout"
                    color={colors.danger}
                    width={18}
                    height={18}
                  />
                  <Text
                    variant="body"
                    style={[styles.menuOptionText, styles.menuOptionDanger]}>
                    Abandonar servidor
                  </Text>
                </Pressable>
              ) : null}
            </View>
          </Popover>
        ) : null}

        {server ? (
          <View
            ref={viewportRef}
            collapsable={false}
            style={styles.channelScroll}>
            <CustomScroll
              testID="channel-list"
              style={styles.channelScrollInner}
              scrollRef={scrollRef}
              scrollEnabled={!dragging}
              onLayout={event => {
                viewportHeightRef.current = event.nativeEvent.layout.height;
              }}
              onScroll={event => {
                const previous = contentOffsetRef.current;
                const {contentOffset, contentSize, layoutMeasurement} =
                  event.nativeEvent;
                contentOffsetRef.current = contentOffset.y;
                if (dragging) return;
                if (
                  contentOffset.y > previous &&
                  hasNextWindow &&
                  contentSize.height -
                    layoutMeasurement.height -
                    contentOffset.y <=
                    48
                )
                  anchor.request('forward');
                else if (
                  contentOffset.y < previous &&
                  hasPreviousWindow &&
                  contentOffset.y <= 48
                )
                  anchor.request('backward');
              }}
              onContentSizeChange={(_width, height) => {
                contentHeightRef.current = height;
                if (
                  !dragging &&
                  viewportHeightRef.current > 0 &&
                  height <= viewportHeightRef.current &&
                  hasNextWindow
                )
                  anchor.request('forward');
              }}>
              {loadingChannels && hasPreviousWindow ? (
                <View style={styles.loadingChannels}>
                  <Text variant="muted">Cargando...</Text>
                </View>
              ) : null}
              <DragDropSurface
                enabled={dragAndDropEnabled}
                dropTarget={{type: 'category', id: DEFAULT_CHANNEL_CATEGORY_ID}}
                accepts="channel"
                dropIndicatorInset={0}
                onDrop={handleDrop}>
                <View style={styles.list}>
                  {[...server.categories]
                    .sort((a, b) => a.index - b.index)
                    .map(category => {
                      const collapsed = collapsedCategories.has(category.id);

                      const isDefaultCategory =
                        category.id === DEFAULT_CHANNEL_CATEGORY_ID;
                      const isDefaultCategoryEmpty =
                        isDefaultCategory && category.channels.length === 0;

                      // El "+" para crear un canal vive fuera del Pressable del header, así que
                      // el hover se maneja en toda la fila: si no, al mover el mouse hacia el
                      // botón se dispara el hover-out y desaparece antes de poder clickearlo.
                      const categoryHoverProps =
                        Platform.OS === 'web'
                          ? ({
                              onMouseEnter: () =>
                                setHoveredCategoryId(category.id),
                              onMouseLeave: () => setHoveredCategoryId(null),
                            } as unknown as ComponentProps<typeof View>)
                          : {};
                      const addButtonVisible = rowActionsVisible(
                        compact,
                        hoveredCategoryId === category.id,
                      );

                      // "Sin categoría" vacía no dibuja header ni placeholder: el drop target
                      // de toda la lista (arriba) permite soltar ahí sin dejar un hueco visible.
                      if (isDefaultCategoryEmpty) {
                        return null;
                      }

                      return (
                        <DragDropSurface
                          key={category.id}
                          enabled={dragAndDropEnabled}
                          dropTarget={{type: 'category', id: category.id}}
                          accepts={
                            category.id === DEFAULT_CHANNEL_CATEGORY_ID
                              ? 'channel'
                              : ['channel', 'category']
                          }
                          dropIndicatorInset={
                            category.id === DEFAULT_CHANNEL_CATEGORY_ID
                              ? 0
                              : spacing.md
                          }
                          onDrop={handleDrop}>
                          <View
                            style={
                              category.id === DEFAULT_CHANNEL_CATEGORY_ID
                                ? styles.uncategorizedChannels
                                : styles.category
                            }>
                            {category.id !== DEFAULT_CHANNEL_CATEGORY_ID ? (
                              <View
                                {...categoryHoverProps}
                                testID={`category-header-row-${category.id}`}
                                style={[
                                  styles.categoryHeaderRow,
                                  hoveredCategoryId === category.id
                                    ? styles.categoryHeaderRowHover
                                    : null,
                                ]}>
                                <View style={styles.categoryHeaderDrag}>
                                  <DragDropSurface
                                    enabled={
                                      dragAndDropEnabled && !!onMoveCategory
                                    }
                                    dragItem={{
                                      type: 'category',
                                      id: category.id,
                                    }}
                                    dragLabel={`Mover categoría ${category.title}. Usá flechas arriba y abajo para reordenar.`}
                                    onKeyboardMove={handleKeyboardMove}>
                                    <Pressable
                                      accessibilityLabel={`Categoría ${category.title}`}
                                      accessibilityRole="button"
                                      accessibilityState={{
                                        expanded: !collapsed,
                                      }}
                                      style={({pressed}) => [
                                        styles.categoryHeader,
                                        pressed ? styles.rowPressed : null,
                                      ]}
                                      onPress={() =>
                                        toggleCategory(category.id)
                                      }>
                                      <Icon
                                        name={
                                          collapsed
                                            ? 'chevronRight'
                                            : 'expandMore'
                                        }
                                        color={
                                          hoveredCategoryId === category.id
                                            ? colors.textPrimary
                                            : colors.textMuted
                                        }
                                        width={16}
                                        height={16}
                                      />
                                      <Text
                                        variant="label"
                                        style={[
                                          styles.categoryTitle,
                                          hoveredCategoryId === category.id &&
                                            styles.categoryTitleHover,
                                        ]}>
                                        {category.title.toUpperCase()}
                                      </Text>
                                    </Pressable>
                                  </DragDropSurface>
                                </View>
                                {onDeleteCategory || onEditCategory ? (
                                  <View
                                    style={[
                                      styles.categoryActions,
                                      {
                                        opacity: addButtonVisible ? 1 : 0,
                                        pointerEvents: addButtonVisible
                                          ? 'auto'
                                          : 'none',
                                      },
                                    ]}
                                    testID={`category-actions-${category.id}`}>
                                    {onEditCategory ? (
                                      <Pressable
                                        accessibilityRole="button"
                                        accessibilityLabel={`Editar categoría ${category.title}`}
                                        hitSlop={
                                          compact ? COMPACT_ACTION_HIT_SLOP : 0
                                        }
                                        style={({pressed}) => [
                                          styles.channelActionButton,
                                          compact
                                            ? styles.channelActionButtonCompact
                                            : null,
                                          pressed
                                            ? styles.channelActionButtonPressed
                                            : null,
                                        ]}
                                        onPress={() =>
                                          onEditCategory({
                                            id: category.id,
                                            name: category.title,
                                          })
                                        }>
                                        <Icon
                                          name="edit"
                                          color={colors.textMuted}
                                          width={16}
                                          height={16}
                                        />
                                      </Pressable>
                                    ) : null}
                                    {onDeleteCategory ? (
                                      <Pressable
                                        accessibilityRole="button"
                                        accessibilityLabel={`Eliminar categoría ${category.title}`}
                                        hitSlop={
                                          compact ? COMPACT_ACTION_HIT_SLOP : 0
                                        }
                                        style={({pressed}) => [
                                          styles.channelActionButton,
                                          compact
                                            ? styles.channelActionButtonCompact
                                            : null,
                                          styles.channelActionButtonDanger,
                                          pressed
                                            ? styles.channelActionButtonPressed
                                            : null,
                                        ]}
                                        onPress={() =>
                                          onDeleteCategory({
                                            id: category.id,
                                            name: category.title,
                                            channelCount:
                                              category.totalCount ??
                                              category.channels.length,
                                          })
                                        }>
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
                                {onCreateChannel && (
                                  <View
                                    style={[
                                      styles.categoryAddButtonWrapper,
                                      {
                                        opacity: addButtonVisible ? 1 : 0,
                                        pointerEvents: addButtonVisible
                                          ? 'auto'
                                          : 'none',
                                      },
                                    ]}>
                                    <Pressable
                                      accessibilityRole="button"
                                      accessibilityLabel={`Crear canal en ${category.title}`}
                                      style={({pressed}) => [
                                        styles.categoryAddButton,
                                        pressed ? styles.rowPressed : null,
                                      ]}
                                      onPress={() =>
                                        onCreateChannel(category.id)
                                      }>
                                      <Icon
                                        name="add"
                                        color={colors.textMuted}
                                        width={16}
                                        height={16}
                                      />
                                    </Pressable>
                                  </View>
                                )}
                              </View>
                            ) : null}

                            {category.id === DEFAULT_CHANNEL_CATEGORY_ID ||
                            !collapsed ? (
                              <View
                                style={
                                  category.id === DEFAULT_CHANNEL_CATEGORY_ID
                                    ? undefined
                                    : styles.categoryChannels
                                }>
                                {[...category.channels]
                                  .sort((a, b) => a.index - b.index)
                                  .map(channel => {
                                    const active =
                                      channel.id === activeChannelId;
                                    const hovered =
                                      hoveredChannelId === channel.id;
                                    const canMuteChannel =
                                      Boolean(openPushMute) &&
                                      channel.kind !== 'voice';
                                    const hasActions = onOpenChannelSettings;
                                    const mentionCount =
                                      channel.mentionCount ??
                                      (channel.hasMention ? 1 : 0);

                                    const actionsVisible = rowActionsVisible(
                                      compact,
                                      hovered,
                                    );

                                    const handleMouseEnter = () =>
                                      setHoveredChannelId(channel.id);
                                    const handleMouseLeave = () =>
                                      setHoveredChannelId(null);

                                    // El hover se escucha en la fila entera y no en el Pressable del canal: las
                                    // acciones de editar/eliminar son hermanas de ese Pressable, y si
                                    // el hover fuera solo del Pressable, al mover el mouse hacia ellas
                                    // se dispararía el hover-out y desaparecerían antes de poder
                                    // clickearlas. Igual que el "+" de la categoría.
                                    const hoverProps =
                                      Platform.OS === 'web'
                                        ? ({
                                            onMouseEnter: handleMouseEnter,
                                            onMouseLeave: handleMouseLeave,
                                          } as unknown as ComponentProps<
                                            typeof View
                                          >)
                                        : {
                                            onHoverIn: handleMouseEnter,
                                            onHoverOut: handleMouseLeave,
                                          };

                                    return (
                                      <DragDropSurface
                                        key={channel.id}
                                        enabled={
                                          dragAndDropEnabled && !!onMoveChannel
                                        }
                                        dragItem={{
                                          type: 'channel',
                                          id: channel.id,
                                        }}
                                        dropTarget={{
                                          type: 'channel',
                                          id: channel.id,
                                        }}
                                        accepts="channel"
                                        dropIndicatorInset={0}
                                        dragLabel={`Mover canal ${channel.name} a otra categoría. Usá flechas arriba y abajo para cambiarla.`}
                                        onDrop={handleDrop}
                                        onKeyboardMove={handleKeyboardMove}>
                                        <View
                                          testID={`channel-row-${channel.id}`}
                                          ref={node =>
                                            anchor.setRow(channel.id, node)
                                          }
                                          style={[
                                            styles.channelRow,
                                            active
                                              ? styles.channelActive
                                              : null,
                                            !active && hovered
                                              ? styles.channelRowHover
                                              : null,
                                          ]}
                                          {...hoverProps}>
                                          <Pressable
                                            accessibilityRole="button"
                                            accessibilityLabel={
                                              mentionCount > 0
                                                ? `Canal ${channel.name}, con ${mentionCountLabel(
                                                    mentionCount,
                                                  )} sin leer`
                                                : channel.hasUnread
                                                  ? `Canal ${channel.name}, con mensajes sin leer`
                                                  : `Canal ${channel.name}`
                                            }
                                            accessibilityState={{
                                              selected: active,
                                            }}
                                            style={({pressed}) => [
                                              styles.channelRowPress,
                                              pressed
                                                ? styles.rowPressed
                                                : null,
                                            ]}
                                            onPress={() =>
                                              onSelectChannel(channel.id)
                                            }>
                                            <ChannelIcon
                                              kind={channel.kind}
                                              color={
                                                active ||
                                                hovered ||
                                                channel.hasUnread ||
                                                mentionCount > 0
                                                  ? colors.textPrimary
                                                  : colors.textMuted
                                              }
                                              size={18}
                                            />
                                            <Text
                                              variant={
                                                active ||
                                                channel.hasUnread ||
                                                mentionCount > 0
                                                  ? 'body'
                                                  : 'muted'
                                              }
                                              style={[
                                                styles.channelName,
                                                !active &&
                                                  hovered &&
                                                  styles.channelNameHover,
                                                (channel.hasUnread ||
                                                  mentionCount > 0) &&
                                                  styles.channelNameUnread,
                                              ]}
                                              numberOfLines={1}>
                                              {channel.name}
                                            </Text>
                                            {mentionCount > 0 ? (
                                              <View
                                                testID={`channel-mention-${channel.id}`}
                                                style={styles.mentionBadge}>
                                                <Text
                                                  variant="hint"
                                                  style={
                                                    styles.mentionBadgeText
                                                  }>
                                                  {formatMentionCount(
                                                    mentionCount,
                                                  )}
                                                </Text>
                                              </View>
                                            ) : channel.hasUnread ? (
                                              <View
                                                testID={`channel-unread-${channel.id}`}
                                                style={styles.dot}
                                              />
                                            ) : null}
                                          </Pressable>
                                          {hasActions && (
                                            <View
                                              style={[
                                                styles.channelActions,
                                                {
                                                  opacity: actionsVisible
                                                    ? 1
                                                    : 0,
                                                  pointerEvents: actionsVisible
                                                    ? 'auto'
                                                    : 'none',
                                                },
                                              ]}
                                              testID={`channel-actions-${channel.id}`}>
                                              {onOpenChannelSettings ? (
                                                <Pressable
                                                  accessibilityRole="button"
                                                  accessibilityLabel={`Configurar canal ${channel.name}`}
                                                  hitSlop={
                                                    compact
                                                      ? COMPACT_ACTION_HIT_SLOP
                                                      : 0
                                                  }
                                                  style={({pressed}) => [
                                                    styles.channelActionButton,
                                                    compact
                                                      ? styles.channelActionButtonCompact
                                                      : null,
                                                    pressed
                                                      ? styles.channelActionButtonPressed
                                                      : null,
                                                  ]}
                                                  onPress={() =>
                                                    onOpenChannelSettings({
                                                      id: channel.id,
                                                      name: channel.name,
                                                      kind: channel.kind,
                                                    })
                                                  }>
                                                  <Icon
                                                    name="settings"
                                                    color={colors.textMuted}
                                                    width={16}
                                                    height={16}
                                                  />
                                                </Pressable>
                                              ) : null}
                                            </View>
                                          )}
                                          {/* Al final, pegado al borde: las acciones ocultas
                                              siguen ocupando lugar y lo corrían a la izquierda. */}
                                          {canMuteChannel && openPushMute ? (
                                            <Pressable
                                              accessibilityRole="button"
                                              accessibilityLabel={`Notificaciones del canal ${channel.name}`}
                                              style={({pressed}) => [
                                                styles.channelActionButton,
                                                compact
                                                  ? styles.channelActionButtonCompact
                                                  : null,
                                                pressed
                                                  ? styles.channelActionButtonPressed
                                                  : null,
                                              ]}
                                              onPress={() =>
                                                openPushMute({
                                                  scope: 'channel',
                                                  id: channel.id,
                                                  label: channel.name,
                                                })
                                              }>
                                              <Icon
                                                name="volumeOff"
                                                color={colors.textMuted}
                                                width={16}
                                                height={16}
                                              />
                                            </Pressable>
                                          ) : null}
                                        </View>
                                        {channel.kind === 'voice' ? (
                                          <VoiceChannelParticipants
                                            channelId={channel.id}
                                            participants={
                                              voiceParticipants[channel.id] ??
                                              []
                                            }
                                          />
                                        ) : null}
                                      </DragDropSurface>
                                    );
                                  })}
                              </View>
                            ) : null}
                          </View>
                        </DragDropSurface>
                      );
                    })}
                </View>
              </DragDropSurface>
              {loadingChannels ? (
                <View
                  style={styles.loadingChannels}
                  testID="channel-window-loading">
                  <Text variant="muted">Cargando...</Text>
                </View>
              ) : null}
            </CustomScroll>
          </View>
        ) : (
          <View style={styles.emptyState}>
            <Text variant="muted">
              {loadingChannels
                ? 'Cargando...'
                : 'Elegí un servidor para ver sus canales.'}
            </Text>
          </View>
        )}

        <VoiceConnectedBar
          onOpenChannel={onOpenVoiceChannel}
          onOpenConversation={onOpenVoiceConversation}
        />
        <UserFooter
          profile={compactProfile.data ?? fullProfile.data}
          avatarUri={
            compactProfile.data
              ? compactProfile.data.photo
              : (fullProfile.data?.photo ?? null)
          }
          onPress={onLogout}
          muted={muted}
          deafened={deafened}
          onToggleMute={onToggleMute}
          onToggleDeafen={onToggleDeafen}
        />

        <ChannelDragPreview />
      </View>
    </ChannelDragProvider>
  );
}

const styles = StyleSheet.create({
  loadingChannels: {alignItems: 'center', paddingVertical: spacing.md},
  column: {
    width: 240,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.card,
  },
  columnCompact: {
    width: undefined,
    flexGrow: 1,
    flexShrink: 1,
  },
  header: {
    height: 56,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.md,
    gap: spacing.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  headerText: {
    fontSize: 16,
    flex: 1,
    minWidth: 0,
  },
  headerActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  addButton: {
    width: 36,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  chevronOpen: {
    transform: [{rotate: '180deg'}],
  },
  actionsPanel: {
    gap: spacing.xs,
    padding: spacing.xs,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
  },
  menuOption: {
    minHeight: 40,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    justifyContent: 'flex-start',
  },
  menuOptionPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  menuOptionHovered: {
    backgroundColor: colors.iconButtonHover,
  },
  menuOptionText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  menuOptionDanger: {
    color: colors.danger,
  },
  menuDangerOption: {
    backgroundColor: colors.dangerSurface,
    borderWidth: 1,
    borderColor: colors.danger,
  },
  menuDangerText: {
    color: colors.danger,
    fontWeight: '600',
  },
  list: {
    paddingVertical: spacing.sm,
    gap: spacing.sm,
  },
  channelScroll: {
    flex: 1,
    minHeight: 0,
  },
  channelScrollInner: {
    flex: 1,
    minHeight: 0,
  },
  floatingPreview: {
    position: 'absolute',
    left: spacing.sm,
    right: spacing.sm,
    zIndex: 30,
    elevation: 8,
    borderRadius: radii.sm,
    backgroundColor: colors.card,
    boxShadow: shadows.raised,
  },
  category: {
    gap: spacing.xs,
  },
  categoryChannels: {
    width: '100%',
    gap: spacing.xs,
  },
  uncategorizedChannels: {
    minHeight: minTouchTarget,
    gap: spacing.xs,
  },
  categoryHeaderRow: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.sm,
  },
  categoryHeaderDrag: {
    flex: 1,
    minWidth: 0,
  },
  categoryHeader: {
    width: '100%',
    minHeight: minTouchTarget,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  categoryActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  categoryAddButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  categoryAddButtonWrapper: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
  },
  categoryTitle: {
    color: colors.textMuted,
  },
  categoryTitleHover: {
    color: colors.textPrimary,
  },
  categoryHeaderRowHover: {
    backgroundColor: colors.iconButtonHover,
    borderRadius: radii.sm,
  },
  channelRow: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: minTouchTarget,
    borderRadius: radii.sm,
  },
  /**
   * Zona que selecciona el canal. Comparte la fila con las acciones de
   * editar/eliminar, que quedan fuera porque en web un botón no puede
   * contener otro botón.
   */
  channelRowPress: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
  },
  channelActive: {
    backgroundColor: colors.iconButtonPress,
  },
  channelRowHover: {
    backgroundColor: colors.iconButtonHover,
  },
  channelNameHover: {
    color: colors.textPrimary,
  },
  channelNameUnread: {
    fontWeight: fontWeights.bold,
  },
  rowPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  channelName: {
    flex: 1,
  },
  channelActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    marginLeft: spacing.sm,
    // La fila ya no aporta el padding lateral (queda en la zona que selecciona
    // el canal), así que las acciones cierran el padding derecho ellas mismas.
    paddingRight: spacing.sm,
  },
  channelActionButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  channelActionButtonCompact: {
    width: COMPACT_ACTION_SIZE,
    height: COMPACT_ACTION_SIZE,
    borderRadius: radii.sm,
  },
  channelActionButtonPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  channelActionButtonDanger: {
    backgroundColor: colors.dangerSurface,
  },
  dot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: colors.textPrimary,
  },
  mentionBadge: {
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    paddingHorizontal: 4,
    backgroundColor: colors.danger,
    alignItems: 'center',
    justifyContent: 'center',
  },
  mentionBadgeText: {
    color: colors.textPrimary,
    fontSize: 11,
    fontWeight: '700',
    lineHeight: 14,
  },
  emptyState: {
    flex: 1,
    padding: spacing.md,
  },
});
