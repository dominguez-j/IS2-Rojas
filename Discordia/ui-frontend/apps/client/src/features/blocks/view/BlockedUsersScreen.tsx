import {useState} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Icon,
  radii,
  Screen,
  SecondaryButton,
  Text,
  colors,
  spacing,
  useToast,
} from '@discordia/design-system';

import {BackButton} from '../../../shared/components/BackButton';
import {useBlocks} from '../../../shared/blocks/BlocksProvider';

export function BlockedUsersScreen({onClose}: {onClose: () => void}) {
  const {users, loading, error, unblock, refresh} = useBlocks();
  const {showToast} = useToast();
  const [pending, setPending] = useState<string | null>(null);

  const handleUnblock = async (username: string) => {
    setPending(username);
    try {
      await unblock(username);
      showToast({tone: 'success', message: `Desbloqueaste a @${username}.`});
    } catch {
      showToast({message: 'No se pudo desbloquear. Intentá de nuevo.'});
    } finally {
      setPending(null);
    }
  };

  return (
    <Screen>
      <View style={styles.header}>
        <BackButton onPress={onClose} accessibilityLabel="Volver" />
        <Text variant="title">Usuarios bloqueados</Text>
      </View>
      <CustomScroll
        style={styles.scroll}
        contentContainerStyle={styles.content}
        testID="blocked-users-scroll">
        {!loading && !error && users.length > 0 ? (
          <View style={styles.summary}>
            <View style={styles.summaryIcon}>
              <Icon name="block" color={colors.danger} width={20} height={20} />
            </View>
            <View style={styles.summaryCopy}>
              <Text variant="subtitle">
                {users.length === 1
                  ? 'Tenés 1 usuario bloqueado'
                  : `Tenés ${users.length} usuarios bloqueados`}
              </Text>
              <Text variant="muted">
                Ninguno de los dos podrá iniciar mensajes directos ni llamadas
                privadas.
              </Text>
            </View>
          </View>
        ) : null}
        {loading ? (
          <View style={styles.state}>
            <Text variant="muted">Cargando usuarios bloqueados…</Text>
          </View>
        ) : null}
        {error ? (
          <View style={styles.state}>
            <Text variant="error">{error}</Text>
            <SecondaryButton
              title="Reintentar"
              onPress={() => void refresh()}
              testID="blocked-users-retry"
            />
          </View>
        ) : null}
        {!loading && !error && users.length === 0 ? (
          <View style={styles.emptyState}>
            <View style={styles.emptyIcon}>
              <Icon
                name="block"
                color={colors.textMuted}
                width={24}
                height={24}
              />
            </View>
            <Text variant="subtitle" style={styles.emptyTitle}>
              No hay usuarios bloqueados
            </Text>
            <Text variant="muted" style={styles.emptyDescription}>
              Cuando bloquees a alguien, aparecerá acá. Mientras el bloqueo esté
              activo, ninguno de los dos podrá iniciar mensajes directos ni
              llamadas privadas.
            </Text>
          </View>
        ) : null}
        {users.map(user => (
          <View key={user.username} style={styles.row}>
            <View style={styles.userIcon}>
              <Icon name="block" color={colors.danger} width={18} height={18} />
            </View>
            <View style={styles.identity}>
              <Text variant="body" numberOfLines={1}>
                @{user.username}
              </Text>
              <Text variant="muted">Bloqueo activo</Text>
            </View>
            <SecondaryButton
              compact
              title={
                pending === user.username ? 'Desbloqueando…' : 'Desbloquear'
              }
              accessibilityLabel={`Desbloquear a @${user.username}`}
              onPress={() => void handleUnblock(user.username)}
              disabled={pending !== null}
              testID={`blocked-user-unblock-${user.username}`}
            />
          </View>
        ))}
      </CustomScroll>
    </Screen>
  );
}

const styles = StyleSheet.create({
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  scroll: {
    flex: 1,
  },
  content: {
    padding: spacing.lg,
    gap: spacing.md,
    flexGrow: 1,
  },
  summary: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.card,
  },
  summaryIcon: {
    width: 40,
    height: 40,
    flexShrink: 0,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  summaryCopy: {
    flex: 1,
    minWidth: 0,
    gap: spacing.xs,
  },
  state: {
    alignItems: 'flex-start',
    gap: spacing.sm,
    paddingVertical: spacing.md,
  },
  emptyState: {
    flex: 1,
    minHeight: 240,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
    padding: spacing.xl,
  },
  emptyIcon: {
    width: 56,
    height: 56,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 28,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  emptyTitle: {
    textAlign: 'center',
  },
  emptyDescription: {
    maxWidth: 380,
    textAlign: 'center',
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.card,
  },
  userIcon: {
    width: 40,
    height: 40,
    flexShrink: 0,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  identity: {
    flex: 1,
    minWidth: 0,
    gap: spacing.xs,
  },
});
