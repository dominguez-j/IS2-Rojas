import {useEffect} from 'react';
import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Text,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {ServerRepository} from '../../model/ServerRepository';
import {useBansViewModel} from '../../viewmodel/useBansViewModel';

type BansContentProps = {
  serverId: string;
  repository: ServerRepository;
  testID?: string;
};

/**
 * Pestaña "Baneos" de los ajustes del servidor: lista los bans vigentes
 * (`GET /servers/{id}/bans`) y levanta el ban de cada usuario para que pueda
 * volver a entrar por invitación.
 */
export function BansContent({serverId, repository, testID}: BansContentProps) {
  const {bans, isLoading, error, success, unbanningUsername, reload, unban} =
    useBansViewModel({serverId, repository});
  const {showToast} = useToast();

  useEffect(() => {
    void reload();
  }, [reload]);

  // Errores y confirmaciones salen por toast, igual que en el resto de la app.
  // El view model limpia ambos estados al reintentar, así que cada intento
  // vuelve a cambiar la dependencia y a anunciar el resultado.
  useEffect(() => {
    if (error) {
      showToast({message: error, testID: 'bans-error'});
    }
  }, [error, showToast]);

  useEffect(() => {
    if (success) {
      showToast({tone: 'success', message: success, testID: 'bans-success'});
    }
  }, [showToast, success]);

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-bans-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Baneos
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Un usuario baneado no vuelve a entrar por invitación hasta que se
          levanta su ban.
        </Text>

        <View style={styles.section}>
          <Text variant="label">USUARIOS BANEADOS</Text>
          {isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando baneos"
              color={colors.accent}
            />
          ) : bans.length === 0 ? (
            <Text variant="muted">No hay usuarios baneados.</Text>
          ) : (
            bans.map(ban => (
              <View
                key={ban.username}
                style={styles.banRow}
                testID={`ban-row-${ban.username}`}>
                <View style={styles.banInfo}>
                  <Text variant="body">@{ban.username}</Text>
                  <Text variant="hint">
                    {`Baneado por @${ban.bannedBy} · ${new Date(
                      ban.bannedAt,
                    ).toLocaleString()}`}
                  </Text>
                  {ban.reason ? (
                    <Text variant="hint">Motivo: {ban.reason}</Text>
                  ) : null}
                </View>
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel={`Levantar el ban de @${ban.username}`}
                  disabled={unbanningUsername !== null}
                  style={styles.unbanButton}
                  onPress={() => void unban(ban.username)}
                  testID={`unban-${ban.username}`}>
                  {unbanningUsername === ban.username ? (
                    <ActivityIndicator color={colors.danger} />
                  ) : (
                    <Text variant="button" style={styles.unbanText}>
                      Levantar ban
                    </Text>
                  )}
                </Pressable>
              </View>
            ))
          )}
        </View>
      </CustomScroll>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    width: '100%',
    padding: spacing.lg,
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    flexGrow: 1,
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
  },
  banRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  banInfo: {
    flex: 1,
    minWidth: 0,
    gap: spacing.xs,
  },
  unbanButton: {
    minWidth: 110,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  unbanText: {
    color: colors.danger,
  },
});
