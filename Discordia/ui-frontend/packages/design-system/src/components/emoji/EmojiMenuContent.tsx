import {useState} from 'react';
import type {ComponentProps} from 'react';
import {
  Image,
  Pressable,
  StyleSheet,
  TextInput,
  View,
  useWindowDimensions,
} from 'react-native';
import type {StyleProp, TextStyle, ViewStyle} from 'react-native';

import {colors, radii, spacing} from '../../tokens';
import {CustomScroll} from '../scroll/CustomScroll';
import {InputPlaceholder} from '../InputPlaceholder';
import {Text} from '../Text';
import {Icon} from '../icons/Icon';
import {EMOJI_CATALOG, searchEmojis} from './emojiCatalog';

type EmojiGroup = {
  title: string;
  /** Emoji que representa la categoría en su pestaña. */
  icon: string;
  chars: readonly string[];
};

const CATEGORY_LABELS: Record<string, {title: string; icon: string}> = {
  'Smileys & Emotion': {title: 'Emoticonos y emociones', icon: '😀'},
  'People & Body': {title: 'Personas y cuerpo', icon: '🧑'},
  'Animals & Nature': {title: 'Animales y naturaleza', icon: '🐶'},
  'Food & Drink': {title: 'Comida y bebida', icon: '🍔'},
  'Travel & Places': {title: 'Viajes y lugares', icon: '✈️'},
  Activities: {title: 'Actividades', icon: '⚽'},
  Objects: {title: 'Objetos', icon: '💡'},
  Symbols: {title: 'Símbolos', icon: '🔣'},
  Flags: {title: 'Banderas', icon: '🏁'},
};

/** Nombre corto (`:joy:`) de cada emoji del catálogo, para la vista previa. */
const EMOJI_NAMES = new Map(
  EMOJI_CATALOG.map(entry => [entry.char, entry.aliases[0] ?? entry.name]),
);

const buildEmojiGroups = (): EmojiGroup[] => {
  const order: string[] = [];
  const byCategory = new Map<string, string[]>();
  for (const entry of EMOJI_CATALOG) {
    let list = byCategory.get(entry.category);
    if (!list) {
      list = [];
      byCategory.set(entry.category, list);
      order.push(entry.category);
    }
    list.push(entry.char);
  }
  const orderedCategories = [
    ...Object.keys(CATEGORY_LABELS),
    ...order.filter(category => !(category in CATEGORY_LABELS)),
  ];
  return orderedCategories.map(category => {
    const labels = CATEGORY_LABELS[category] ?? {
      title: category,
      icon: '❔',
    };
    return {
      ...labels,
      chars: byCategory.get(category) ?? [],
    };
  });
};

const EMOJI_GROUPS = buildEmojiGroups();
const DEFAULT_EMOJI_CATEGORY =
  CATEGORY_LABELS['Smileys & Emotion']?.title ?? EMOJI_GROUPS[0]?.title ?? '';

// El buscador debe poder recibir foco al clickearlo dentro del popover.
const searchFocusProps = {
  onMouseDown: (event: {stopPropagation: () => void}) =>
    event.stopPropagation(),
} as unknown as ComponentProps<typeof TextInput>;

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

/**
 * Emoji con imagen propia (p. ej. los personalizados de un servidor). El menú no
 * conoce cómo se escribe en el texto: al elegirlo entrega `value` a `onSelect`.
 */
export type CustomEmojiOption = {
  id: string;
  name: string;
  imageUrl: string;
  value: string;
};

/** Pestaña de los emojis con imagen; va primera porque son los propios del contexto. */
const CUSTOM_CATEGORY = {title: 'Emojis del servidor', icon: ''};

/** Lo que muestra la franja de abajo al pasar el mouse por un emoji. */
type EmojiPreview =
  | {kind: 'unicode'; char: string; name: string}
  | {kind: 'custom'; imageUrl: string; name: string};

export type EmojiMenuContentProps = {
  /** Se ejecuta con el emoji elegido; el panel sigue abierto para elegir más. */
  onSelect: (emoji: string) => void;
  /**
   * Emojis con imagen del servidor, en su propia pestaña y en la búsqueda por nombre. Si se pasa
   * (aunque sea vacía) la pestaña aparece siempre, porque el contexto es un servidor; sin ella
   * (DMs, perfil) no hay pestaña.
   */
  customEmojis?: readonly CustomEmojiOption[];
  /**
   * Enfoca el buscador al montar. Tiene sentido en el popover (desktop); en
   * presentaciones de teclado o en línea se deja en `false` para no abrir el
   * teclado del sistema.
   */
  autoFocusSearch?: boolean;
  /** Foco del buscador (para no cerrar ediciones que lo contienen). */
  onSearchFocus?: () => void;
  onSearchBlur?: () => void;
  /** Sizing del contenedor, según la presentación que lo aloja. */
  style?: StyleProp<ViewStyle>;
  /**
   * Franja con el emoji y su nombre al pasar el mouse. Solo donde hay mouse (el
   * popover web): en una pantalla táctil no hay hover y quedaría vacía.
   */
  showPreview?: boolean;
};

/**
 * Contenido del selector de emojis: buscador, pestañas de categorías y grilla
 * sobre el catálogo completo. No incluye contenedor flotante propio: lo
 * alojan `EmojiPickerButton` (popover o bottom sheet) o directamente un
 * caller que lo quiera en línea en su layout (p. ej. campos de perfil).
 */
export function EmojiMenuContent({
  onSelect,
  customEmojis,
  autoFocusSearch = false,
  onSearchFocus,
  onSearchBlur,
  style,
  showPreview = false,
}: EmojiMenuContentProps) {
  const {height: windowHeight} = useWindowDimensions();
  const [hovered, setHovered] = useState<string | null>(null);
  const [preview, setPreview] = useState<EmojiPreview | null>(null);
  const [hoveredTab, setHoveredTab] = useState<string | null>(null);
  const [searchFocused, setSearchFocused] = useState(false);
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState(DEFAULT_EMOJI_CATEGORY);

  // Más alto que antes (180) para ver más filas, sin pasarse de la ventana.
  const resultsHeight = Math.max(120, Math.min(280, windowHeight * 0.38));
  const trimmedQuery = query.trim();
  const normalizedQuery = trimmedQuery.toLowerCase();
  const hasServerTab = customEmojis !== undefined;
  const serverEmojis = customEmojis ?? [];
  const groups = hasServerTab
    ? [{...CUSTOM_CATEGORY, chars: []}, ...EMOJI_GROUPS]
    : EMOJI_GROUPS;
  const showingEmptyServer =
    trimmedQuery === '' &&
    category === CUSTOM_CATEGORY.title &&
    serverEmojis.length === 0;
  const visible =
    trimmedQuery !== ''
      ? searchEmojis(query).map(entry => entry.char)
      : category === CUSTOM_CATEGORY.title
        ? []
        : (EMOJI_GROUPS.find(group => group.title === category)?.chars ?? []);
  const visibleCustom =
    trimmedQuery !== ''
      ? serverEmojis.filter(emoji =>
          emoji.name.toLowerCase().includes(normalizedQuery),
        )
      : category === CUSTOM_CATEGORY.title
        ? serverEmojis
        : [];

  const customGrid = visibleCustom.map(emoji => (
    <Pressable
      key={emoji.id}
      accessibilityRole="button"
      accessibilityLabel={`Emoji :${emoji.name}:`}
      style={[styles.item, hovered === emoji.id && styles.itemHover]}
      onPress={() => {
        onSelect(emoji.value);
        setHovered(null);
      }}
      onHoverIn={() => {
        setHovered(emoji.id);
        setPreview({
          kind: 'custom',
          imageUrl: emoji.imageUrl,
          name: emoji.name,
        });
      }}
      onHoverOut={() => setHovered(null)}>
      <Image
        source={{uri: emoji.imageUrl}}
        style={styles.customImage}
        resizeMode="contain"
        accessibilityIgnoresInvertColors
      />
    </Pressable>
  ));

  const grid = visible.map(emoji => (
    <Pressable
      key={emoji}
      accessibilityRole="button"
      accessibilityLabel={`Emoji ${emoji}`}
      style={[styles.item, hovered === emoji && styles.itemHover]}
      onPress={() => {
        onSelect(emoji);
        setHovered(null);
      }}
      onHoverIn={() => {
        setHovered(emoji);
        setPreview({
          kind: 'unicode',
          char: emoji,
          name: EMOJI_NAMES.get(emoji) ?? '',
        });
      }}
      onHoverOut={() => setHovered(null)}>
      <Text style={styles.emoji}>{emoji}</Text>
    </Pressable>
  ));

  return (
    <View testID="emoji-menu" style={[styles.menu, style]}>
      <View
        testID="emoji-search-shell"
        style={[
          styles.searchShell,
          searchFocused && styles.searchShellFocused,
        ]}>
        <TextInput
          testID="emoji-search-input"
          style={[styles.search, noNativeFocusRing]}
          value={query}
          onChangeText={setQuery}
          onFocus={() => {
            setSearchFocused(true);
            onSearchFocus?.();
          }}
          onBlur={() => {
            setSearchFocused(false);
            onSearchBlur?.();
          }}
          placeholder="Buscar emoji…"
          placeholderTextColor="transparent"
          underlineColorAndroid="transparent"
          autoFocus={autoFocusSearch}
          {...searchFocusProps}
        />
        {query ? null : (
          <InputPlaceholder text="Buscar emoji…" style={styles.placeholder} />
        )}
      </View>
      {trimmedQuery === '' ? (
        <View style={styles.tabs}>
          {groups.map(group => {
            const active = group.title === category;
            return (
              <Pressable
                key={group.title}
                accessibilityRole="button"
                accessibilityLabel={`Categoría ${group.title}`}
                accessibilityState={{selected: active}}
                style={[
                  styles.tab,
                  hoveredTab === group.title && styles.tabHover,
                  active && styles.tabActive,
                ]}
                onHoverIn={() => setHoveredTab(group.title)}
                onHoverOut={() => setHoveredTab(null)}
                onPress={() => setCategory(group.title)}>
                {group.title === CUSTOM_CATEGORY.title ? (
                  <Icon
                    name="dns"
                    color={active ? colors.textPrimary : colors.textMuted}
                    width={18}
                    height={18}
                  />
                ) : (
                  <Text style={styles.tabIcon}>{group.icon}</Text>
                )}
              </Pressable>
            );
          })}
        </View>
      ) : null}
      <Text variant="label" style={styles.sectionTitle}>
        {trimmedQuery !== '' ? 'Resultados' : category}
      </Text>
      <CustomScroll style={[styles.resultsScroll, {height: resultsHeight}]}>
        {showingEmptyServer ? (
          <Text
            variant="muted"
            style={styles.emptyResults}
            testID="emoji-server-empty">
            Este servidor todavía no tiene emojis propios. Quien tenga permiso
            para gestionar emojis puede subirlos desde Ajustes del servidor →
            Emojis.
          </Text>
        ) : visible.length + visibleCustom.length > 0 ? (
          <View style={styles.grid}>
            {customGrid}
            {grid}
          </View>
        ) : (
          <Text variant="muted" style={styles.emptyResults}>
            No se encontraron emojis
          </Text>
        )}
      </CustomScroll>
      {/* Alto fijo: aparecer y desaparecer no mueve la grilla. */}
      {showPreview ? (
        <View style={styles.preview} testID="emoji-preview">
          {preview ? (
            <>
              {preview.kind === 'custom' ? (
                <Image
                  source={{uri: preview.imageUrl}}
                  style={styles.previewImage}
                  resizeMode="contain"
                  accessibilityIgnoresInvertColors
                />
              ) : (
                <Text style={styles.previewEmoji}>{preview.char}</Text>
              )}
              <Text variant="body" style={styles.previewName} numberOfLines={1}>
                {preview.name ? `:${preview.name}:` : ''}
              </Text>
            </>
          ) : (
            <Text variant="muted" style={styles.previewHint}>
              Pasá el mouse por un emoji para ver su nombre.
            </Text>
          )}
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  menu: {
    gap: spacing.xs,
    padding: spacing.xs,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
  },
  searchShell: {
    width: '100%',
    backgroundColor: colors.input,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  searchShellFocused: {
    borderColor: colors.accent,
  },
  search: {
    width: '100%',
    backgroundColor: 'transparent',
    color: colors.textPrimary,
    fontSize: 14,
    borderWidth: 0,
    borderColor: 'transparent',
    outlineWidth: 0,
    outlineColor: 'transparent',
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
  },
  placeholder: {
    left: spacing.sm,
    right: spacing.sm,
    top: spacing.xs,
    fontSize: 14,
  },
  resultsScroll: {},
  // Una sola fila de íconos: antes eran chips de texto en tres filas que tapaban la grilla.
  tabs: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    paddingBottom: spacing.xs,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
  },
  tab: {
    width: 32,
    height: 32,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  tabHover: {
    backgroundColor: colors.input,
  },
  tabActive: {
    backgroundColor: colors.iconButtonHover,
  },
  tabIcon: {
    fontSize: 18,
    lineHeight: 22,
  },
  sectionTitle: {
    color: colors.textMuted,
    textTransform: 'uppercase',
    fontSize: 11,
    fontWeight: '700',
    paddingHorizontal: spacing.xs,
  },
  grid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 2,
    width: '100%',
  },
  emptyResults: {
    padding: spacing.sm,
  },
  item: {
    width: 40,
    height: 40,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  itemHover: {
    backgroundColor: colors.iconButtonHover,
  },
  emoji: {
    fontSize: 24,
    lineHeight: 30,
  },
  customImage: {
    width: 28,
    height: 28,
  },
  preview: {
    height: 40,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    borderTopWidth: 1,
    borderTopColor: colors.divider,
  },
  previewEmoji: {
    fontSize: 24,
    lineHeight: 30,
  },
  previewImage: {
    width: 26,
    height: 26,
  },
  previewName: {
    flex: 1,
    minWidth: 0,
    fontWeight: '600',
  },
  previewHint: {
    fontSize: 12,
  },
});
