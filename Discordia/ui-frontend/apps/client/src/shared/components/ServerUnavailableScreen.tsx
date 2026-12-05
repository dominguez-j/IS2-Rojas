import {useState} from 'react';
import {StyleSheet, View, useWindowDimensions} from 'react-native';

import {
  DiscordiaMascot,
  PrimaryButton,
  SecondaryButton,
  Screen,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

export function ServerUnavailableScreen({
  onRetry,
  onBack,
}: {
  onRetry?: () => Promise<void>;
  onBack?: () => void;
}) {
  const [retrying, setRetrying] = useState(false);
  const {width} = useWindowDimensions();

  const retry = () => {
    if (!onRetry || retrying) return;
    setRetrying(true);
    void onRetry()
      .catch(() => undefined)
      .finally(() => setRetrying(false));
  };

  return (
    <Screen>
      <View style={styles.content}>
        <View style={styles.mascotCard}>
          <DiscordiaMascot
            size={Math.min(180, Math.max(120, width - spacing.lg * 4))}
            accessibilityLabel="Capibara de Discordia descansando"
          />
        </View>
        <Text variant="title" style={styles.title}>
          No pudimos conectar con Discordia
        </Text>
        <Text variant="muted" style={styles.message}>
          El servidor no está disponible en este momento. Probá nuevamente en
          unos minutos.
        </Text>
        {onRetry ? (
          <View style={styles.actions}>
            <PrimaryButton
              title="Reintentar"
              onPress={retry}
              loading={retrying}
            />
            {onBack ? (
              <SecondaryButton
                title="Volver"
                onPress={onBack}
                disabled={retrying}
              />
            ) : null}
          </View>
        ) : null}
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  content: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.lg,
  },
  mascotCard: {
    padding: spacing.lg,
    borderRadius: radii.md,
    backgroundColor: colors.card,
  },
  title: {
    marginTop: spacing.xl,
    textAlign: 'center',
  },
  message: {
    maxWidth: 420,
    marginTop: spacing.sm,
    textAlign: 'center',
  },
  actions: {
    width: '100%',
    maxWidth: 320,
    gap: spacing.sm,
    marginTop: spacing.lg,
  },
});
