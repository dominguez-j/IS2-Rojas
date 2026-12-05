import {useCallback, useEffect, useMemo, useState} from 'react';
import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormActions,
  Text,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import {FadeModal} from '../../../../shared/components/FadeModal';
import {MemberModerationModal} from './MemberModerationModal';
import type {ReportTargetType, ServerMember} from '../../model/ServerModel';
import type {ServerRepository} from '../../model/ServerRepository';
import {useReportsViewModel} from '../../viewmodel/useReportsViewModel';
import {useMemberModerationViewModel} from '../../viewmodel/useMemberModerationViewModel';
import type {MemberModerationAction} from '../../viewmodel/useMemberModerationViewModel';

function messageExcerpt(context: string | null): string | null {
  if (!context) return null;
  const separator = context.indexOf(':');
  const excerpt =
    separator >= 0 ? context.slice(separator + 1).trim() : context.trim();
  return excerpt || null;
}

type ReportsContentProps = {
  serverId: string;
  repository: ServerRepository;
  testID?: string;
  myPermissions?: string[];
  isOwner?: boolean;
  currentUsername?: string | null;
  roles?: {name: string; position: number}[];
  currentMember?: ServerMember | null;
};

function createMinimalMember(username: string, name?: string): ServerMember {
  return {
    id: '',
    name: name || username,
    username,
    initials: username.substring(0, 2).toUpperCase(),
    color: colors.textMuted,
    state: 'hidden' as const,
    profileStatus: 'ready' as const,
    joinedAt: '',
    roles: [],
  };
}

/**
 * Pestaña "Reportes" de los ajustes del servidor: lista los reportes pendientes
 * agrupados por target y permite resolverlos con acciones de moderación.
 */
export function ReportsContent({
  serverId,
  repository,
  testID,
  myPermissions,
  isOwner = false,
  currentUsername,
  roles = [],
  currentMember,
}: ReportsContentProps) {
  const {
    groups,
    isLoading,
    error,
    clearError,
    pendingAction,
    resolve,
    resolveWithAction,
    reload,
  } = useReportsViewModel({serverId, repository});
  const {showToast} = useToast();

  const [actionModal, setActionModal] = useState<{
    visible: boolean;
    reportId: number | null;
    targetType: ReportTargetType | null;
    targetRef: string | null;
  }>({
    visible: false,
    reportId: null,
    targetType: null,
    targetRef: null,
  });

  const [channelIdModal, setChannelIdModal] = useState<{
    visible: boolean;
    reportId: number | null;
    messageId: string | null;
    muteAuthor: boolean;
    targetUsername: string | null;
    targetType: ReportTargetType | null;
    targetRef: string | null;
    channelId: string | null;
  }>({
    visible: false,
    reportId: null,
    messageId: null,
    muteAuthor: false,
    targetUsername: null,
    targetType: null,
    targetRef: null,
    channelId: null,
  });

  const {
    pending: moderationPending,
    isSubmitting: isModerating,
    error: moderationError,
    open: openModeration,
    close: closeModeration,
    clearError: clearModerationError,
    confirm: confirmModeration,
  } = useMemberModerationViewModel({
    serverId,
    repository,
    roles: roles as any,
    myPermissions,
    currentMember,
    currentUsername,
    isOwner,
  });
  // Error de la resolución posterior a un ban/expulsión exitoso.
  const [moderationResolveError, setModerationResolveError] = useState<
    string | null
  >(null);
  // El borrado desde Reportes también falla dentro del modal, no en la lista.
  const [channelIdError, setChannelIdError] = useState<string | null>(null);

  useEffect(() => {
    void reload();
  }, [reload]);

  useEffect(() => {
    // Con el modal de borrado abierto, el error se muestra dentro del modal.
    if (error && !channelIdModal.visible) {
      showToast({message: error, testID: 'reports-error'});
    }
  }, [channelIdModal.visible, error, showToast]);

  const dismissModerationError = useCallback(() => {
    clearModerationError();
    setModerationResolveError(null);
  }, [clearModerationError]);
  const dismissChannelIdError = useCallback(() => setChannelIdError(null), []);
  const closeChannelIdModal = useCallback(() => {
    setChannelIdModal({
      visible: false,
      reportId: null,
      messageId: null,
      muteAuthor: false,
      targetUsername: null,
      targetType: null,
      targetRef: null,
      channelId: null,
    });
    setChannelIdError(null);
    clearError();
  }, [clearError]);

  const handleActionSelect = useCallback(
    (
      action:
        | 'resolve_only'
        | 'ban'
        | 'kick'
        | 'delete_message'
        | 'delete_message_and_mute',
    ) => {
      if (
        !actionModal.reportId ||
        !actionModal.targetType ||
        !actionModal.targetRef
      )
        return;

      switch (action) {
        case 'resolve_only':
          setActionModal({
            visible: false,
            reportId: null,
            targetType: null,
            targetRef: null,
          });
          void resolveWithAction(
            actionModal.reportId,
            {type: 'resolve_only'},
            actionModal.targetType,
          );
          break;
        case 'ban':
          if (actionModal.targetType === 'user') {
            setActionModal(current => ({...current, visible: false}));
            const member = createMinimalMember(actionModal.targetRef);
            setModerationResolveError(null);
            openModeration('ban' as MemberModerationAction, member);
          }
          break;
        case 'kick':
          if (actionModal.targetType === 'user') {
            setActionModal(current => ({...current, visible: false}));
            const member = createMinimalMember(actionModal.targetRef);
            setModerationResolveError(null);
            openModeration('kick' as MemberModerationAction, member);
          }
          break;
        case 'delete_message':
        case 'delete_message_and_mute':
          setActionModal(current => ({...current, visible: false}));
          setChannelIdError(null);
          const firstReport = groups.find(
            g =>
              g.targetType === actionModal.targetType &&
              g.targetRef === actionModal.targetRef,
          );
          const firstMessageReport = firstReport?.recentReports[0];
          const messageId =
            firstMessageReport?.targetRef || actionModal.targetRef;
          const targetUsername =
            firstReport?.recentReports[0]?.context?.split(':', 1)[0]?.trim() ||
            undefined;
          setChannelIdModal({
            visible: true,
            reportId: actionModal.reportId,
            messageId: messageId,
            muteAuthor: action === 'delete_message_and_mute',
            targetUsername: targetUsername ?? null,
            targetType: actionModal.targetType,
            targetRef: actionModal.targetRef,
            channelId: firstMessageReport?.messageChannelId ?? null,
          });
          break;
      }
    },
    [actionModal, resolveWithAction, openModeration, groups],
  );

  const handleModerationConfirm = useCallback(
    async (reason?: string) => {
      if (
        !actionModal.reportId ||
        !actionModal.targetType ||
        !moderationPending
      )
        return;

      try {
        await confirmModeration(reason);
        const actionType = moderationPending.action;
        await resolveWithAction(
          actionModal.reportId,
          {
            type: actionType as 'ban' | 'kick',
            reason: reason || '',
          },
          actionModal.targetType,
        );
        closeModeration();
      } catch {
        setModerationResolveError(
          'No se pudo resolver el reporte. Intentá nuevamente.',
        );
      }
    },
    [
      actionModal,
      confirmModeration,
      resolveWithAction,
      moderationPending,
      closeModeration,
    ],
  );

  const handleDeleteMessageConfirm = useCallback(async () => {
    if (
      !channelIdModal.reportId ||
      !channelIdModal.messageId ||
      !channelIdModal.targetType
    )
      return;

    setChannelIdError(null);
    try {
      const resolved = await resolveWithAction(
        channelIdModal.reportId,
        {
          type: channelIdModal.muteAuthor
            ? 'delete_message_and_mute'
            : 'delete_message',
          channelId: channelIdModal.channelId ?? undefined,
          messageId: channelIdModal.messageId,
          targetUsername: channelIdModal.targetUsername ?? undefined,
          durationSeconds: 3600,
        },
        channelIdModal.targetType,
      );
      if (!resolved) {
        setChannelIdError('No se pudo borrar el mensaje.');
        return;
      }

      closeChannelIdModal();
      showToast({
        message: channelIdModal.muteAuthor
          ? 'Mensaje borrado, autor silenciado por 1 hora y reporte resuelto'
          : 'Mensaje borrado y reporte resuelto',
        testID: 'reports-delete-confirm-success',
      });
    } catch {
      setChannelIdError('No se pudo borrar el mensaje.');
    }
  }, [channelIdModal, closeChannelIdModal, resolveWithAction, showToast]);

  const availableActions = useMemo(() => {
    if (!actionModal.targetType) return [];

    const options = [
      {id: 'resolve_only', label: 'No hacer nada y cerrar reporte'},
    ];

    if (actionModal.targetType === 'user') {
      const canBan = myPermissions?.includes('ban_members') || isOwner;
      const canKick = myPermissions?.includes('kick_members') || isOwner;

      if (canBan) options.push({id: 'ban', label: 'Resolver + Banear'});
      if (canKick) options.push({id: 'kick', label: 'Resolver + Expulsar'});
    }

    if (actionModal.targetType === 'message') {
      options.push({
        id: 'delete_message',
        label: 'Borrar mensaje y cerrar reporte',
      });
      options.push({
        id: 'delete_message_and_mute',
        label: 'Borrar mensaje y silenciar autor (1 hora)',
      });
    }

    return options;
  }, [actionModal.targetType, myPermissions, isOwner]);

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-reports-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}>
        <Text variant="title" style={styles.contentTitle}>
          Reportes
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Contenido reportado por los miembros, pendiente de revisión.
        </Text>

        <View style={styles.section}>
          {isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando reportes"
              color={colors.accent}
            />
          ) : groups.length === 0 ? (
            <Text variant="muted">No hay reportes pendientes.</Text>
          ) : (
            groups.map(group => (
              <View
                key={`${group.targetType}:${group.targetRef}`}
                style={styles.groupRow}
                testID={`report-group-${group.targetType}-${group.targetRef}`}>
                <View style={styles.groupHeader}>
                  <Text variant="body" style={styles.groupTitle}>
                    {group.targetType === 'user'
                      ? `Usuario reportado: @${group.targetRef}`
                      : 'Mensaje reportado'}
                  </Text>
                  {group.targetType === 'message' ? (
                    <Text variant="hint">
                      {`Autor: @${
                        group.recentReports[0]?.context
                          ?.split(':', 1)[0]
                          ?.trim() || 'usuario'
                      }`}
                    </Text>
                  ) : null}
                  <Text variant="hint" style={styles.groupCount}>
                    {group.pendingCount} reporte
                    {group.pendingCount !== 1 ? 's' : ''} pendiente
                    {group.pendingCount !== 1 ? 's' : ''} de revisión
                  </Text>
                </View>

                <View style={styles.groupReports}>
                  {group.recentReports.map(report => (
                    <View
                      key={report.id}
                      style={styles.entryRow}
                      testID={`report-${report.id}`}>
                      <View style={styles.entryBody}>
                        {report.targetType === 'message' ? (
                          <Text variant="body">
                            {`Mensaje: ${messageExcerpt(report.context) ?? 'No disponible'}`}
                          </Text>
                        ) : null}
                        <Text variant="body" style={styles.entryText}>
                          {`@${report.reporter} reportó este contenido`}
                        </Text>
                        <Text variant="body">{`Motivo: ${report.reason}`}</Text>
                        <Text variant="hint">
                          {new Date(report.createdAt).toLocaleString()}
                        </Text>
                      </View>
                    </View>
                  ))}
                </View>

                <View style={styles.groupActions}>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel={`Resolver grupo de reportes`}
                    disabled={pendingAction !== null}
                    style={({pressed}) => [
                      styles.actionButton,
                      styles.resolveButton,
                      pressed && styles.buttonPressed,
                    ]}
                    onPress={() => {
                      const firstReport = group.recentReports[0];
                      if (firstReport) {
                        setActionModal({
                          visible: true,
                          reportId: firstReport.id,
                          targetType: group.targetType,
                          targetRef: group.targetRef,
                        });
                      }
                    }}
                    testID={`report-group-resolve-${group.targetType}-${group.targetRef}`}>
                    <Text variant="button" style={styles.buttonText}>
                      Revisar reporte
                    </Text>
                  </Pressable>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel={`Descartar grupo de reportes`}
                    disabled={pendingAction !== null}
                    style={({pressed}) => [
                      styles.actionButton,
                      styles.dismissButton,
                      pressed && styles.buttonPressed,
                    ]}
                    onPress={() => {
                      const firstReport = group.recentReports[0];
                      if (firstReport) {
                        void resolve(firstReport.id, 'dismissed');
                      }
                    }}
                    testID={`report-group-dismiss-${group.targetType}-${group.targetRef}`}>
                    <Text variant="button" style={styles.buttonText}>
                      Descartar todo
                    </Text>
                  </Pressable>
                </View>
              </View>
            ))
          )}
        </View>
      </CustomScroll>

      {/* Modal de selección de acción */}
      <FadeModal
        visible={actionModal.visible}
        onClose={() =>
          setActionModal({
            visible: false,
            reportId: null,
            targetType: null,
            targetRef: null,
          })
        }
        testID="report-action-modal">
        <View style={styles.modalCard}>
          <Text variant="title">Resolver reporte</Text>
          <Text variant="subtitle">
            {actionModal.targetType === 'user'
              ? `Acciones para @${actionModal.targetRef}`
              : `Acciones para el mensaje`}
          </Text>

          <View style={styles.modalActions}>
            {availableActions.map(option => (
              <Pressable
                key={option.id}
                accessibilityRole="button"
                style={({pressed}) => [
                  styles.modalActionButton,
                  pressed && styles.buttonPressed,
                ]}
                onPress={() => handleActionSelect(option.id as any)}
                testID={`report-action-${option.id}`}>
                <Text variant="body" style={styles.modalActionText}>
                  {option.label}
                </Text>
              </Pressable>
            ))}
          </View>

          <Pressable
            accessibilityRole="button"
            style={({pressed}) => [
              styles.actionButton,
              styles.dismissButton,
              pressed && styles.buttonPressed,
              styles.cancelButton,
            ]}
            onPress={() =>
              setActionModal({
                visible: false,
                reportId: null,
                targetType: null,
                targetRef: null,
              })
            }
            testID="report-action-cancel">
            <Text variant="button" style={styles.buttonText}>
              Cancelar
            </Text>
          </Pressable>
        </View>
      </FadeModal>

      {/* Modal de Ban/Kick */}
      {moderationPending && (
        <MemberModerationModal
          action={moderationPending.action}
          member={moderationPending.member}
          error={moderationError ?? moderationResolveError}
          isSubmitting={isModerating}
          onConfirm={handleModerationConfirm}
          onCancel={() => {
            dismissModerationError();
            closeModeration();
            setActionModal({
              visible: false,
              reportId: null,
              targetType: null,
              targetRef: null,
            });
          }}
          onErrorDismiss={dismissModerationError}
          testID="report-moderation-modal"
          requireReason={true}
        />
      )}

      {/* Modal para pedir Channel ID */}
      <FadeModal
        visible={channelIdModal.visible}
        onClose={closeChannelIdModal}
        testID="report-channelid-modal"
        feedback={
          channelIdError
            ? {
                message: channelIdError,
                onDismiss: dismissChannelIdError,
                testID: 'reports-delete-confirm-error',
              }
            : null
        }>
        <View style={styles.modalCard}>
          <Text variant="title">
            {channelIdModal.muteAuthor
              ? 'Borrar y silenciar autor'
              : 'Borrar mensaje'}
          </Text>
          <Text variant="subtitle">
            Se borrará el mensaje reportado del canal asociado.
          </Text>

          <FormActions
            cancelTitle="Cancelar"
            onCancel={closeChannelIdModal}
            submitTitle="Borrar Mensaje"
            onSubmit={handleDeleteMessageConfirm}
            submitDisabled={!channelIdModal.messageId}
            isSubmitting={pendingAction !== null}
            submitTestID="report-channelid-submit"
          />
        </View>
      </FadeModal>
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
  entryRow: {
    gap: spacing.sm,
    padding: spacing.sm,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  entryBody: {
    gap: spacing.xs,
  },
  entryText: {
    fontWeight: '700',
  },
  entryReason: {
    lineHeight: 20,
  },
  entryActions: {
    flexDirection: 'row',
    gap: spacing.sm,
  },
  actionButton: {
    flex: 1,
    minHeight: 40,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  resolveButton: {
    backgroundColor: colors.accent,
  },
  dismissButton: {
    backgroundColor: colors.input,
  },
  buttonText: {
    color: colors.textPrimary,
  },
  buttonPressed: {
    opacity: 0.8,
  },
  groupRow: {
    gap: spacing.sm,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
    backgroundColor: colors.card,
  },
  groupHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: spacing.sm,
  },
  groupTitle: {
    fontWeight: '700',
  },
  groupCount: {
    color: colors.textMuted,
  },
  groupReports: {
    gap: spacing.xs,
    marginBottom: spacing.sm,
  },
  groupActions: {
    flexDirection: 'row',
    gap: spacing.sm,
  },
  modalCard: {
    width: 480,
    maxWidth: '92%',
    gap: spacing.md,
    padding: spacing.xl,
    paddingTop: spacing.xl + spacing.md,
    backgroundColor: colors.card,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  modalActions: {
    gap: spacing.sm,
    marginBottom: spacing.md,
  },
  modalActionButton: {
    padding: spacing.md,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    alignItems: 'center',
  },
  modalActionText: {
    color: colors.textPrimary,
  },
  channelIdInput: {
    padding: spacing.md,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    color: colors.textPrimary,
    fontSize: 16,
  },
  cancelButton: {
    marginTop: spacing.sm,
    width: '100%',
  },
});
