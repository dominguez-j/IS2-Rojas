import {useMemo} from 'react';
import {
  Keyboard,
  Pressable,
  StyleSheet,
  View,
  useWindowDimensions,
} from 'react-native';

import {
  Avatar,
  CustomScroll,
  DropdownSelect,
  FormModal,
  Icon,
  PrimaryButton,
  SearchField,
  Text,
  colors,
  radii,
  spacing,
  type IconName,
} from '@discordia/design-system';

import type {ChatMessage} from '../model/ServerModel';
import {useMessageAuthors} from '../viewmodel/useMessageAuthors';
import {useMessageSearchViewModel} from '../viewmodel/useMessageSearchViewModel';

export type MessageSearchPageLike<T extends ChatMessage> = {
  items: T[];
  total: number;
};

export type MessageSearchModalShellProps<T extends ChatMessage> = {
  title: string;
  subtitle?: string;
  closeLabel: string;
  /** Prefijo de los `testID`: cada búsqueda conserva los suyos. */
  testIDPrefix: string;
  searchMessages: (
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<MessageSearchPageLike<T>>;
  /** Opciones del filtro por autor; sin al menos dos no se muestra el selector. */
  authorOptions?: readonly {label: string; value: string}[];
  /** Canal o conversación del resultado; se muestra junto al autor. */
  resultLocation?: (result: T) => {icon: IconName; label: string};
  onSelectResult: (result: T) => void;
  onClose: () => void;
  currentUserColor: string;
  currentUserName?: string;
  currentUserInitials?: string;
  currentUserPhoto?: string | null;
};

/**
 * Modal de búsqueda compartido por canales y mensajes directos: mismo filtro,
 * misma lista de resultados y misma paginación. Cada feature solo aporta el
 * texto, el destino y de dónde salen los autores.
 */
export function MessageSearchModalShell<T extends ChatMessage>({
  title,
  subtitle,
  closeLabel,
  testIDPrefix,
  searchMessages,
  authorOptions,
  resultLocation,
  onSelectResult,
  onClose,
  currentUserColor,
  currentUserName,
  currentUserInitials,
  currentUserPhoto = null,
}: MessageSearchModalShellProps<T>) {
  const {
    query,
    setQuery,
    author,
    setAuthor,
    results,
    page,
    total,
    totalPages,
    loading,
    error,
    hasSearched,
    search,
    goToPage,
  } = useMessageSearchViewModel<T>({searchMessages});
  const displayedResults = useMessageAuthors(results, currentUserColor).map(
    result =>
      result.isCurrentUser
        ? {
            ...result,
            authorName: currentUserName ?? result.authorName,
            authorInitials: currentUserInitials ?? result.authorInitials,
            authorColor: currentUserColor,
            authorPhoto: currentUserPhoto,
          }
        : result,
  );
  const {height} = useWindowDimensions();
  // Con zoom alto (o ventanas bajas) hay que achicar el bloque de resultados y
  // los gaps para que el modal no desborde el recuadro y la paginación quede visible.
  const tight = height < 760;
  const resultsMaxHeight = Math.max(
    80,
    Math.min(320, height * (tight ? 0.2 : 0.32)),
  );
  const showAuthorFilter = (authorOptions?.length ?? 0) > 1;
  // En mobile el teclado tapa los resultados: se cierra al buscar o al cambiar de página. La
  // tecla "buscar" ya lo cerraba, pero el botón "Buscar" y la paginación no.
  const runSearch = () => {
    Keyboard.dismiss();
    void search();
  };
  const showPage = (target: number) => {
    Keyboard.dismiss();
    goToPage(target);
  };
  const pageNumbers = useMemo(
    () => visiblePageNumbers(page, totalPages),
    [page, totalPages],
  );

  return (
    <FormModal
      closeLabel={closeLabel}
      onClose={onClose}
      testID={`${testIDPrefix}-modal`}>
      <View style={[styles.content, tight && styles.contentTight]}>
        <View style={styles.header}>
          <Icon
            name="search"
            color={colors.textPrimary}
            width={24}
            height={24}
          />
          <Text variant="title" style={styles.title}>
            {title}
          </Text>
        </View>
        {subtitle && !tight ? <Text variant="muted">{subtitle}</Text> : null}

        <SearchField
          value={query}
          onChangeText={setQuery}
          onSubmitEditing={runSearch}
          placeholder="Buscar en los mensajes"
          testID={`${testIDPrefix}-input`}
        />

        {showAuthorFilter ? (
          <DropdownSelect
            testID={`${testIDPrefix}-author`}
            label="Autor"
            placeholder="Todos los autores"
            value={author}
            onValueChange={setAuthor}
            onBlur={() => undefined}
            editable
            options={[...(authorOptions ?? [])]}
          />
        ) : null}

        <PrimaryButton
          title="Buscar"
          onPress={runSearch}
          loading={loading}
          disabled={!query.trim() && !author.trim()}
          testID={`${testIDPrefix}-submit`}
        />

        {hasSearched && !error && !tight ? (
          <Text variant="muted" testID={`${testIDPrefix}-total`}>
            {total === 1 ? '1 resultado' : `${total} resultados`}
          </Text>
        ) : null}

        {error ? (
          <Text variant="error" testID={`${testIDPrefix}-error`}>
            {error}
          </Text>
        ) : null}

        {!error && hasSearched && !loading && results.length === 0 ? (
          <View style={styles.empty} testID={`${testIDPrefix}-empty`}>
            <Icon
              name="search"
              color={colors.textMuted}
              width={40}
              height={40}
            />
            <Text variant="body" style={styles.emptyTitle}>
              Sin resultados
            </Text>
            <Text variant="muted" style={styles.emptyDescription}>
              No se encontraron mensajes que coincidan con la búsqueda.
            </Text>
          </View>
        ) : null}

        {displayedResults.length > 0 ? (
          <CustomScroll
            key={`${testIDPrefix}-page-${page}`}
            testID={`${testIDPrefix}-results`}
            style={[styles.results, {maxHeight: resultsMaxHeight}]}
            contentSized
            contentContainerStyle={styles.resultsContent}
            keyboardShouldPersistTaps="handled">
            {displayedResults.map(result => {
              const location = resultLocation?.(result);
              return (
                <Pressable
                  key={result.id}
                  accessibilityRole="button"
                  accessibilityLabel={
                    location
                      ? `Abrir mensaje de ${result.authorName} en ${location.label}`
                      : `Abrir mensaje de ${result.authorName}`
                  }
                  onPress={() => {
                    onSelectResult(result);
                    onClose();
                  }}
                  testID={`${testIDPrefix}-result-${result.id}`}
                  style={({pressed}) => [
                    styles.result,
                    pressed ? styles.resultPressed : null,
                  ]}>
                  <Avatar
                    testID={`${testIDPrefix}-avatar-${result.id}`}
                    label={result.authorInitials}
                    color={result.authorColor}
                    uri={result.authorPhoto}
                    size={32}
                    crop={result.authorCrop}
                  />
                  <View style={styles.resultBody}>
                    <View style={styles.resultMeta}>
                      <Text variant="body" style={styles.author}>
                        {result.authorName}
                      </Text>
                      {location ? (
                        <>
                          <Icon
                            name={location.icon}
                            color={colors.textMuted}
                            width={14}
                            height={14}
                          />
                          <Text
                            variant="muted"
                            numberOfLines={1}
                            style={styles.location}>
                            {location.label}
                          </Text>
                        </>
                      ) : null}
                      <Text variant="hint" style={styles.time}>
                        {result.time}
                      </Text>
                    </View>
                    <Text variant="muted" numberOfLines={2}>
                      {result.text}
                    </Text>
                  </View>
                </Pressable>
              );
            })}
          </CustomScroll>
        ) : null}

        {hasSearched && totalPages > 1 ? (
          <View style={styles.pagination} testID={`${testIDPrefix}-pagination`}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Página anterior"
              accessibilityState={{disabled: page === 1 || loading}}
              disabled={page === 1 || loading}
              onPress={() => showPage(page - 1)}
              style={({pressed}) => [
                styles.pageArrow,
                (page === 1 || loading) && styles.pageButtonDisabled,
                pressed && styles.pageButtonPressed,
              ]}>
              <Icon
                name="arrowBack"
                color={colors.textMuted}
                width={18}
                height={18}
              />
            </Pressable>
            {pageNumbers.map((value, index) =>
              value === null ? (
                <Text
                  key={`ellipsis-${index}`}
                  variant="muted"
                  style={styles.pageEllipsis}>
                  …
                </Text>
              ) : (
                <Pressable
                  key={value}
                  accessibilityRole="button"
                  accessibilityLabel={`Página ${value}`}
                  accessibilityState={{selected: value === page}}
                  disabled={loading}
                  onPress={() => showPage(value)}
                  style={({pressed}) => [
                    styles.pageButton,
                    value === page && styles.pageButtonActive,
                    loading && styles.pageButtonDisabled,
                    pressed && styles.pageButtonPressed,
                  ]}>
                  <Text
                    variant="body"
                    style={
                      value === page ? styles.pageButtonTextActive : undefined
                    }>
                    {value}
                  </Text>
                </Pressable>
              ),
            )}
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Página siguiente"
              accessibilityState={{disabled: page === totalPages || loading}}
              disabled={page === totalPages || loading}
              onPress={() => showPage(page + 1)}
              style={({pressed}) => [
                styles.pageArrow,
                (page === totalPages || loading) && styles.pageButtonDisabled,
                pressed && styles.pageButtonPressed,
              ]}>
              <Icon
                name="chevronRight"
                color={colors.textMuted}
                width={18}
                height={18}
              />
            </Pressable>
          </View>
        ) : null}
      </View>
    </FormModal>
  );
}

/** Ventana de páginas con primera/última y elipsis cuando hay muchas. */
function visiblePageNumbers(
  current: number,
  totalPages: number,
): (number | null)[] {
  if (totalPages <= 7) {
    return Array.from({length: totalPages}, (_, index) => index + 1);
  }

  const selected = [
    1,
    Math.max(2, current - 1),
    current,
    Math.min(totalPages - 1, current + 1),
    totalPages,
  ];
  const pages = [...new Set(selected)].sort((a, b) => a - b);
  const result: (number | null)[] = [];
  pages.forEach((value, index) => {
    const previous = pages[index - 1];
    if (previous !== undefined && value - previous > 1) {
      result.push(null);
    }
    result.push(value);
  });
  return result;
}

const styles = StyleSheet.create({
  content: {
    gap: spacing.md,
    flexShrink: 1,
    minHeight: 0,
  },
  contentTight: {
    gap: spacing.sm,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingRight: spacing.lg,
  },
  title: {
    flex: 1,
  },
  empty: {
    alignItems: 'center',
    gap: spacing.xs,
    paddingVertical: spacing.lg,
  },
  emptyTitle: {
    fontWeight: '700',
  },
  emptyDescription: {
    textAlign: 'center',
  },
  results: {
    flexGrow: 0,
    flexShrink: 1,
    minHeight: 0,
  },
  resultsContent: {
    gap: spacing.xs,
  },
  result: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.sm,
    padding: spacing.sm,
    // El indicador de scroll se superpone al borde derecho del listado; este
    // gutter evita que la hora del resultado quede debajo de la barra.
    paddingRight: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  resultPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  resultBody: {
    flex: 1,
    minWidth: 0,
    gap: 2,
  },
  resultMeta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minWidth: 0,
  },
  author: {
    fontWeight: '700',
    flexShrink: 1,
  },
  location: {
    flexShrink: 1,
  },
  time: {
    marginLeft: 'auto',
    flexShrink: 0,
  },
  pagination: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  pageButton: {
    minWidth: 32,
    height: 32,
    borderRadius: radii.sm,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: colors.input,
  },
  pageButtonActive: {
    backgroundColor: colors.accent,
  },
  pageButtonDisabled: {
    opacity: 0.45,
  },
  pageButtonPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  pageButtonTextActive: {
    color: colors.accentText,
    fontWeight: '700',
  },
  pageArrow: {
    width: 32,
    height: 32,
    borderRadius: radii.sm,
    alignItems: 'center',
    justifyContent: 'center',
  },
  pageEllipsis: {
    paddingHorizontal: spacing.xs,
  },
});
