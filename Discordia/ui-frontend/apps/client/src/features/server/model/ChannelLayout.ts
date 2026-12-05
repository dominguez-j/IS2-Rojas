import type {Channel, ChannelCategory, ServerDetail} from './ServerModel';

export const DEFAULT_CHANNEL_CATEGORY_ID = 'default';

export type ChannelLayoutPreferences = {
  categoryOrder: string[];
  channelCategoryById: Record<string, string>;
  channelOrderByCategory?: Record<string, string[]>;
};

export type ChannelLayoutDragItem =
  | {type: 'channel'; id: string}
  | {type: 'category'; id: string}
  | {type: 'role'; id: string};

export type CategoryDropPosition = 'before' | 'after';

/**
 * Reescribe los `index` de categorías y canales como su rango denso en el array (0..n-1). El
 * backend devuelve `position` sobre la lista completa (incluidos canales ocultos para el usuario),
 * pero el sidebar trabaja solo con los visibles: normalizar al rango visible mantiene el arrastre y
 * el movimiento con teclado consistentes con la lista filtrada.
 */
export function withChannelIndexes(
  categories: ChannelCategory[],
): ChannelCategory[] {
  return categories.map((category, index) => ({
    ...category,
    index,
    channels: category.channels.map((channel, channelIndex) => ({
      ...channel,
      index: channelIndex,
    })),
  }));
}

function orderedLayout(categories: ChannelCategory[]): ChannelCategory[] {
  return [...categories]
    .sort((a, b) => a.index - b.index)
    .map(category => ({
      ...category,
      channels: [...category.channels].sort((a, b) => a.index - b.index),
    }));
}

function withDefaultCategory(categories: ChannelCategory[]): ChannelCategory[] {
  if (
    categories.some(category => category.id === DEFAULT_CHANNEL_CATEGORY_ID)
  ) {
    return categories;
  }
  return [
    {
      id: DEFAULT_CHANNEL_CATEGORY_ID,
      title: 'Sin categoría',
      index: 0,
      channels: [],
    },
    ...categories,
  ];
}

export function applyChannelLayoutPreferences(
  server: ServerDetail,
  preferences: ChannelLayoutPreferences,
): ServerDetail {
  const categories = withDefaultCategory(server.categories).map(category => ({
    ...category,
    channels: [] as Channel[],
  }));
  const categoryById = new Map(
    categories.map(category => [category.id, category]),
  );
  const sourceCategoryByChannel = new Map<string, string>();
  const originalChannelIndex = new Map<string, number>();

  for (const category of server.categories) {
    category.channels.forEach(channel => {
      sourceCategoryByChannel.set(channel.id, category.id);
      originalChannelIndex.set(channel.id, channel.index);
    });
  }

  for (const category of server.categories) {
    for (const channel of category.channels) {
      const targetId =
        preferences.channelCategoryById[channel.id] ??
        sourceCategoryByChannel.get(channel.id) ??
        DEFAULT_CHANNEL_CATEGORY_ID;
      const target =
        categoryById.get(targetId) ?? categoryById.get(category.id);
      target?.channels.push(channel);
    }
  }

  const savedCategoryIndex = new Map(
    preferences.categoryOrder.map((id, index) => [id, index]),
  );
  categories.sort((a, b) => {
    if (a.id === DEFAULT_CHANNEL_CATEGORY_ID) return -1;
    if (b.id === DEFAULT_CHANNEL_CATEGORY_ID) return 1;
    const aIndex = savedCategoryIndex.get(a.id);
    const bIndex = savedCategoryIndex.get(b.id);
    if (aIndex !== undefined && bIndex !== undefined) return aIndex - bIndex;
    if (aIndex !== undefined) return -1;
    if (bIndex !== undefined) return 1;
    return a.index - b.index;
  });

  for (const category of categories) {
    const savedChannelIndex = new Map(
      (preferences.channelOrderByCategory?.[category.id] ?? []).map(
        (id, index) => [id, index],
      ),
    );
    category.channels.sort((a, b) => {
      const aIndex = savedChannelIndex.get(a.id);
      const bIndex = savedChannelIndex.get(b.id);
      if (aIndex !== undefined && bIndex !== undefined) return aIndex - bIndex;
      if (aIndex !== undefined) return -1;
      if (bIndex !== undefined) return 1;
      return (
        (originalChannelIndex.get(a.id) ?? a.index) -
        (originalChannelIndex.get(b.id) ?? b.index)
      );
    });
  }

  return {
    ...server,
    categories: withChannelIndexes(categories),
  };
}

export function moveChannelToCategory(
  categories: ChannelCategory[],
  channelId: string,
  targetCategoryId: string,
  targetIndex?: number,
): ChannelCategory[] {
  const orderedCategories = orderedLayout(categories);
  const source = orderedCategories.find(category =>
    category.channels.some(channel => channel.id === channelId),
  );
  const target = orderedCategories.find(
    category => category.id === targetCategoryId,
  );
  if (!source || !target) return categories;

  const sourceIndex = source.channels.findIndex(
    channel => channel.id === channelId,
  );
  if (source.id === target.id) {
    const requestedIndex = targetIndex ?? source.channels.length;
    const indexAfterRemoval =
      requestedIndex > sourceIndex ? requestedIndex - 1 : requestedIndex;
    if (indexAfterRemoval === sourceIndex) return categories;
  }

  const movedChannel = source.channels[sourceIndex];
  if (!movedChannel) return categories;

  const updated = orderedCategories.map(category => ({
    ...category,
    channels: category.channels.filter(channel => channel.id !== channelId),
  }));
  const updatedTarget = updated.find(
    category => category.id === targetCategoryId,
  );
  if (!updatedTarget) return categories;

  const adjustedTargetIndex =
    targetIndex !== undefined &&
    source.id === target.id &&
    sourceIndex < targetIndex
      ? targetIndex - 1
      : targetIndex;
  const insertionIndex = Math.max(
    0,
    Math.min(
      adjustedTargetIndex ?? updatedTarget.channels.length,
      updatedTarget.channels.length,
    ),
  );
  updatedTarget.channels.splice(insertionIndex, 0, movedChannel);

  return withChannelIndexes(updated);
}

export function moveCategory(
  categories: ChannelCategory[],
  sourceCategoryId: string,
  targetCategoryId: string,
  position: CategoryDropPosition,
): ChannelCategory[] {
  if (
    sourceCategoryId === targetCategoryId ||
    sourceCategoryId === DEFAULT_CHANNEL_CATEGORY_ID
  ) {
    return categories;
  }

  const orderedCategories = orderedLayout(categories);
  const sourceIndex = orderedCategories.findIndex(
    category => category.id === sourceCategoryId,
  );
  const targetIndex = orderedCategories.findIndex(
    category => category.id === targetCategoryId,
  );
  if (sourceIndex < 0 || targetIndex < 0) return categories;
  if (
    targetCategoryId === DEFAULT_CHANNEL_CATEGORY_ID &&
    orderedCategories[0]?.id === DEFAULT_CHANNEL_CATEGORY_ID &&
    sourceIndex === 1
  ) {
    return categories;
  }

  const reordered = [...orderedCategories];
  const [source] = reordered.splice(sourceIndex, 1);
  const updatedTargetIndex = reordered.findIndex(
    category => category.id === targetCategoryId,
  );
  const firstMovableCategoryIndex =
    orderedCategories[0]?.id === DEFAULT_CHANNEL_CATEGORY_ID ? 1 : 0;
  const insertionIndex =
    targetCategoryId === DEFAULT_CHANNEL_CATEGORY_ID
      ? 1
      : Math.max(
          firstMovableCategoryIndex,
          updatedTargetIndex + (position === 'after' ? 1 : 0),
        );
  reordered.splice(insertionIndex, 0, source!);
  return withChannelIndexes(reordered);
}

export function preferencesForCategories(
  categories: ChannelCategory[],
): ChannelLayoutPreferences {
  const orderedCategories = orderedLayout(categories);
  return {
    categoryOrder: orderedCategories.map(category => category.id),
    channelCategoryById: Object.fromEntries(
      orderedCategories.flatMap(category =>
        [...category.channels]
          .sort((a, b) => a.index - b.index)
          .map(channel => [channel.id, category.id]),
      ),
    ),
    channelOrderByCategory: Object.fromEntries(
      orderedCategories.map(category => [
        category.id,
        [...category.channels]
          .sort((a, b) => a.index - b.index)
          .map(channel => channel.id),
      ]),
    ),
  };
}
