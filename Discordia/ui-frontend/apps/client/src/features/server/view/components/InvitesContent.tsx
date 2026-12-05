import {useEffect} from 'react';
import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';
import {useIsFocused, useRouter} from 'expo-router';

import {
  CustomScroll,
  Icon,
  Text,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {ServerInvitationRepository} from '../../../inviteServer/model/ServerInvitationRepository';
import {useActiveInvitationsViewModel} from '../../../inviteServer/viewmodel/useActiveInvitationsViewModel';

type InvitesContentProps = {
  serverId: string;
  serverName: string;
  repository: ServerInvitationRepository;
  testID?: string;
};

function formatDate(dateString: string): string {
  return new Date(dateString).toLocaleDateString('es', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

function formatTime(dateString: string): string {
  return new Date(dateString).toLocaleTimeString('es', {
    hour: '2-digit',
    minute: '2-digit',
  });
}

/**
 * Pestaña "Invitaciones" de los ajustes del servidor: lista los enlaces
 * activos con su revocación y abre el modal `invite-server` (mismo flujo que
 * "Invitar personas" del menú del servidor) para crear nuevos. El modal es el
 * único lugar donde se crea y copia el enlace.
 */
export function InvitesContent({
  serverId,
  serverName,
  repository,
  testID,
}: InvitesContentProps) {
  const router = useRouter();
  const isFocused = useIsFocused();
  const {
    activeInvitations,
    isLoading,
    error,
    revokingInvitationId,
    reload,
    revokeInvitation,
  } = useActiveInvitationsViewModel({serverId, repository});
  const {showToast} = useToast();

  // Carga inicial y refresco: el foco vuelve cada vez que se cierra el modal
  // de invitar, que crea invitaciones encima de esta pantalla.
  useEffect(() => {
    if (!isFocused) {
      return;
    }
    void reload();
  }, [isFocused, reload]);

  // El error de carga/revocación sale por toast en vez de un alert inline;
  // el view model lo limpia al volver a cargar, así cada reintento avisa.
  useEffect(() => {
    if (error) {
      showToast({message: error, testID: 'active-invitations-error'});
    }
  }, [error, showToast]);

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-invites-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <View style={styles.header}>
          <Text variant="title" style={styles.contentTitle}>
            Invitaciones
          </Text>
          <Pressable
            accessibilityRole="button"
            style={styles.createButton}
            onPress={() =>
              router.push({
                pathname: '/invite-server',
                params: {serverId, serverName},
              })
            }
            testID="invites-create-button">
            <Icon name="add" color={colors.accentText} width={20} height={20} />
            <Text variant="button" style={styles.createButtonText}>
              Crear invitación
            </Text>
          </Pressable>
        </View>

        <Text variant="subtitle" style={styles.contentSubtitle}>
          Creá enlaces para que se unan al servidor y gestioná los que están
          activos.
        </Text>

        <View style={styles.activeSection}>
          <Text variant="label">INVITACIONES ACTIVAS</Text>
          {isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando invitaciones activas"
              color={colors.accent}
            />
          ) : activeInvitations.length === 0 ? (
            <View style={styles.emptyState}>
              <Icon
                name="personAdd"
                color={colors.textMuted}
                width={32}
                height={32}
              />
              <Text variant="muted" style={styles.emptyStateText}>
                No hay invitaciones activas.{'\n'}
                Creá una para que se unan al servidor.
              </Text>
            </View>
          ) : (
            activeInvitations.map(invitation => (
              <View
                key={invitation.invitationId}
                style={styles.invitationCard}
                testID={`active-invitation-${invitation.invitationId}`}>
                <View style={styles.cardHeader}>
                  <View style={styles.cardHeaderLeft}>
                    <Icon
                      name="personAdd"
                      color={colors.accent}
                      width={16}
                      height={16}
                    />
                    <Text variant="body" style={styles.cardTitle}>
                      Invitación de {invitation.createdBy}
                    </Text>
                  </View>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel="Revocar invitación"
                    disabled={revokingInvitationId !== null}
                    style={styles.revokeButton}
                    onPress={() =>
                      void revokeInvitation(invitation.invitationId)
                    }>
                    {revokingInvitationId === invitation.invitationId ? (
                      <ActivityIndicator color={colors.danger} />
                    ) : (
                      <Text variant="button" style={styles.revokeText}>
                        Revocar
                      </Text>
                    )}
                  </Pressable>
                </View>

                <View style={styles.cardBody}>
                  <View style={styles.infoRow}>
                    <Text variant="hint" style={styles.infoLabel}>
                      Creada
                    </Text>
                    <Text variant="body">
                      {formatDate(invitation.createdAt)} a las{' '}
                      {formatTime(invitation.createdAt)}
                    </Text>
                  </View>

                  <View style={styles.infoRow}>
                    <Text variant="hint" style={styles.infoLabel}>
                      Vencimiento
                    </Text>
                    <Text variant="body">
                      {invitation.expiresAt
                        ? `${formatDate(invitation.expiresAt)} a las ${formatTime(invitation.expiresAt)}`
                        : 'No vence'}
                    </Text>
                  </View>

                  <View style={styles.infoRow}>
                    <Text variant="hint" style={styles.infoLabel}>
                      Usos
                    </Text>
                    <Text variant="body">
                      {invitation.maxUses === null
                        ? `${invitation.useCount} usados · sin límite`
                        : `${invitation.useCount} de ${invitation.maxUses} usados`}
                    </Text>
                  </View>

                  {invitation.maxUses !== null ? (
                    <View style={styles.progressBarContainer}>
                      <View
                        style={[
                          styles.progressBar,
                          {
                            width: `${Math.min(
                              (invitation.useCount / invitation.maxUses) * 100,
                              100,
                            )}%`,
                          },
                        ]}
                      />
                    </View>
                  ) : null}
                </View>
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
    padding: spacing.lg,
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    flexGrow: 1,
    gap: spacing.lg,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  contentTitle: {
    fontWeight: '700',
  },
  createButton: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: radii.sm,
    backgroundColor: colors.accent,
  },
  createButtonText: {
    color: colors.accentText,
    fontWeight: '600',
  },
  contentSubtitle: {
    lineHeight: 20,
  },
  activeSection: {
    gap: spacing.sm,
  },
  emptyState: {
    alignItems: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.xl,
  },
  emptyStateText: {
    textAlign: 'center',
    lineHeight: 20,
  },
  invitationCard: {
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
    overflow: 'hidden',
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
    padding: spacing.md,
    backgroundColor: colors.card,
  },
  cardHeaderLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    flex: 1,
    minWidth: 0,
  },
  cardTitle: {
    fontWeight: '600',
    flex: 1,
  },
  revokeButton: {
    minWidth: 92,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  revokeText: {
    color: colors.danger,
  },
  cardBody: {
    padding: spacing.md,
    gap: spacing.sm,
  },
  infoRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
  },
  infoLabel: {
    color: colors.textMuted,
    minWidth: 90,
  },
  progressBarContainer: {
    height: 4,
    borderRadius: radii.sm,
    backgroundColor: colors.divider,
    overflow: 'hidden',
  },
  progressBar: {
    height: '100%',
    backgroundColor: colors.accent,
    borderRadius: radii.sm,
  },
});
