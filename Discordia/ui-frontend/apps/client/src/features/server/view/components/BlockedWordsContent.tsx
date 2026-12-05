import {useEffect, useState} from 'react';
import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Icon,
  PrimaryButton,
  Text,
  TextField,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {ServerRepository} from '../../model/ServerRepository';
import {
  normalizeBlockedWord,
  useBlockedWordsViewModel,
} from '../../viewmodel/useBlockedWordsViewModel';

type BlockedWordsContentProps = {
  serverId: string;
  repository: ServerRepository;
  testID?: string;
};

/**
 * Pestaña "Palabras prohibidas" de los ajustes del servidor: lista las palabras
 * que bloquean el envío de mensajes y permite reemplazarlas. Los mensajes que
 * las contengan como palabra completa no se envían.
 */
export function BlockedWordsContent({
  serverId,
  repository,
  testID,
}: BlockedWordsContentProps) {
  const {
    words,
    isLoading,
    isSaving,
    error,
    success,
    addWord,
    removeWord,
    save,
    reload,
  } = useBlockedWordsViewModel({serverId, repository});
  const {showToast} = useToast();
  const [draft, setDraft] = useState('');
  const [selectedWords, setSelectedWords] = useState<string[]>([]);

  useEffect(() => {
    void reload();
  }, [reload]);

  useEffect(() => {
    if (error) {
      showToast({message: error, testID: 'blocked-words-error'});
    }
  }, [error, showToast]);

  useEffect(() => {
    if (success) {
      showToast({
        tone: 'success',
        message: success,
        testID: 'blocked-words-success',
      });
    }
  }, [showToast, success]);

  const handleAdd = () => {
    const addError = addWord(draft);
    if (addError) {
      showToast({message: addError, testID: 'blocked-words-add-error'});
      return;
    }
    const word = normalizeBlockedWord(draft);
    if (word) {
      void save([...words, word].sort());
    }
    setDraft('');
  };

  const toggleWord = (word: string) => {
    setSelectedWords(current =>
      current.includes(word)
        ? current.filter(item => item !== word)
        : [...current, word],
    );
  };

  const removeSelected = () => {
    if (selectedWords.length === 0) return;
    const selected = new Set(selectedWords);
    selectedWords.forEach(removeWord);
    setSelectedWords([]);
    void save(words.filter(word => !selected.has(word)));
  };

  return (
    <View style={styles.contentInner} testID={testID}>
      {/* Título, alta y encabezado quedan fijos: scrollea solo la lista de palabras. */}
      <Text variant="title" style={styles.contentTitle}>
        Palabras prohibidas
      </Text>
      <Text variant="subtitle" style={styles.contentSubtitle}>
        Los servidores nuevos arrancan con una lista sugerida que podés editar.
        Los mensajes que contengan alguna de estas palabras no se envían y se le
        avisa al autor. También se bloquean las variantes con números o
        símbolos, como h0la u hol4.
      </Text>

      <View style={styles.section}>
        <Text variant="label">AGREGAR PALABRA</Text>
        <View style={styles.addRow}>
          <View style={styles.addField}>
            <TextField
              label="Palabra"
              placeholder="Escribí una palabra"
              value={draft}
              onChangeText={setDraft}
              onSubmitEditing={handleAdd}
              maxLength={64}
              testID="blocked-word-input"
            />
          </View>
          <View style={styles.addButton}>
            <PrimaryButton
              title="Agregar"
              disabled={!draft.trim()}
              onPress={handleAdd}
              testID="blocked-word-add"
            />
          </View>
        </View>
      </View>

      <View style={[styles.section, styles.wordsSection]}>
        <View style={styles.wordsHeader}>
          <Text variant="label">PALABRAS ({words.length})</Text>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Quitar ${selectedWords.length} palabras seleccionadas`}
            disabled={isSaving || selectedWords.length === 0}
            style={[
              styles.removeSelectedButton,
              selectedWords.length === 0 && styles.removeSelectedButtonDisabled,
            ]}
            onPress={removeSelected}
            testID="remove-selected-words">
            <Icon
              name="delete"
              color={
                selectedWords.length === 0 ? colors.placeholder : colors.danger
              }
              width={18}
              height={18}
            />
            <Text
              variant="hint"
              style={[
                styles.removeSelectedText,
                selectedWords.length === 0 && styles.removeSelectedTextDisabled,
              ]}>
              Quitar {selectedWords.length}
            </Text>
          </Pressable>
        </View>
        <CustomScroll
          testID="settings-blocked-words-scroll"
          style={styles.scroll}
          contentContainerStyle={styles.scrollContent}
          keyboardShouldPersistTaps="handled">
          {isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando palabras prohibidas"
              color={colors.accent}
            />
          ) : words.length === 0 ? (
            <Text variant="muted">No hay palabras prohibidas.</Text>
          ) : (
            <View style={styles.wordGrid}>
              {words.map(word => (
                <Pressable
                  key={word}
                  accessibilityRole="checkbox"
                  accessibilityState={{checked: selectedWords.includes(word)}}
                  accessibilityLabel={`Seleccionar ${word}`}
                  disabled={isSaving}
                  style={[
                    styles.wordCell,
                    selectedWords.includes(word) && styles.wordCellSelected,
                  ]}
                  onPress={() => toggleWord(word)}
                  testID={`blocked-word-${word}`}>
                  <Text variant="body" style={styles.wordText}>
                    {word}
                  </Text>
                  <Icon
                    name="checkCircle"
                    color={
                      selectedWords.includes(word)
                        ? colors.accent
                        : colors.divider
                    }
                    width={18}
                    height={18}
                  />
                </Pressable>
              ))}
            </View>
          )}
        </CustomScroll>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    width: '100%',
    padding: spacing.lg,
  },
  // La lista toma el alto que queda debajo del alta y scrollea sola.
  wordsSection: {
    flex: 1,
    minHeight: 0,
    marginBottom: 0,
  },
  scroll: {
    flex: 1,
    minHeight: 0,
  },
  scrollContent: {
    paddingRight: spacing.md,
    paddingBottom: spacing.md,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  section: {
    gap: spacing.sm,
    marginBottom: spacing.lg,
  },
  addRow: {
    flexDirection: 'row',
    alignItems: 'flex-end',
    gap: spacing.md,
  },
  addField: {
    flex: 1,
    minWidth: 0,
  },
  addButton: {
    minWidth: 120,
    paddingBottom: spacing.md,
  },
  wordGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  wordsHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  wordCell: {
    flexGrow: 0,
    flexShrink: 1,
    flexBasis: 140,
    minWidth: 120,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
    padding: spacing.sm,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  wordCellSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.iconButtonHover,
  },
  wordText: {
    flex: 1,
    minWidth: 0,
  },
  removeSelectedButton: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minHeight: 32,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  removeSelectedText: {
    color: colors.danger,
  },
  removeSelectedButtonDisabled: {
    backgroundColor: colors.iconButtonHover,
  },
  removeSelectedTextDisabled: {
    color: colors.placeholder,
  },
});
