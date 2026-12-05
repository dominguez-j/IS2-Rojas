import {Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Text,
  colors,
  fontWeights,
  radii,
  spacing,
} from '@discordia/design-system';

import {
  mentionKindLabel,
  type MentionCandidate,
} from '../model/MentionCandidates';

type MentionSuggestionsProps = {
  candidates: readonly MentionCandidate[];
  activeIndex: number;
  onSelect: (candidate: MentionCandidate) => void;
};

/** Lista flotante de miembros y roles para completar una mención. */
export function MentionSuggestions({
  candidates,
  activeIndex,
  onSelect,
}: MentionSuggestionsProps) {
  if (candidates.length === 0) return null;
  return (
    <View testID="mention-suggestions" style={styles.card}>
      <Text variant="label" style={styles.title}>
        Mencionar
      </Text>
      <CustomScroll
        contentSized
        keyboardShouldPersistTaps="handled"
        style={styles.list}>
        {candidates.map((candidate, index) => {
          const title =
            candidate.kind === 'user' ? candidate.label : `@${candidate.value}`;
          const detail =
            candidate.kind === 'user'
              ? candidate.label.toLowerCase() === candidate.value.toLowerCase()
                ? mentionKindLabel(candidate.kind)
                : `@${candidate.value}`
              : mentionKindLabel(candidate.kind);
          return (
            <Pressable
              key={`${candidate.kind}:${candidate.value}`}
              testID={`mention-option-${candidate.kind}-${candidate.value}`}
              accessibilityRole="button"
              accessibilityLabel={
                candidate.kind === 'user'
                  ? `Mencionar ${candidate.label} (@${candidate.value})`
                  : `Mencionar ${candidate.value}`
              }
              onPress={() => onSelect(candidate)}
              style={({pressed}) => [
                styles.row,
                index === activeIndex && styles.rowActive,
                pressed && styles.rowPressed,
              ]}>
              <Text variant="body" style={styles.label} numberOfLines={1}>
                {title}
              </Text>
              <Text variant="hint" style={styles.kind} numberOfLines={1}>
                {detail}
              </Text>
            </Pressable>
          );
        })}
      </CustomScroll>
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.card,
    borderColor: colors.divider,
    borderWidth: 1,
    borderRadius: radii.md,
    paddingVertical: spacing.xs,
    maxHeight: 280,
    overflow: 'hidden',
  },
  title: {
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
  },
  list: {
    flexGrow: 0,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
  },
  rowActive: {
    backgroundColor: colors.iconButtonHover,
  },
  rowPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  label: {
    flexShrink: 1,
    fontWeight: fontWeights.medium,
  },
  kind: {
    flexShrink: 0,
  },
});
