import {useEffect} from 'react';
import {ActivityIndicator, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  Icon,
  SecondaryButton,
  Text,
  colors,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';
import type {IconName} from '@discordia/design-system';

import type {
  ModerationAuditAction,
  ModerationAuditEntry,
} from '../../model/ServerModel';
import type {ServerRepository} from '../../model/ServerRepository';
import {useAuditLogViewModel} from '../../viewmodel/useAuditLogViewModel';

type AuditLogContentProps = {
  serverId: string;
  repository: ServerRepository;
  testID?: string;
};

/** Ícono y tono por tipo de acción, para distinguir cada registro de un vistazo. */
const ACTION_VISUALS: Record<
  ModerationAuditAction,
  {icon: IconName; color: string}
> = {
  ban: {icon: 'block', color: colors.danger},
  unban: {icon: 'undo', color: colors.success},
  kick: {icon: 'personRemove', color: colors.danger},
  mute: {icon: 'volumeOff', color: colors.warning},
  unmute: {icon: 'volumeOn', color: colors.success},
  role_created: {icon: 'personAdd', color: colors.accent},
  role_updated: {icon: 'edit', color: colors.accent},
  role_deleted: {icon: 'delete', color: colors.danger},
  role_assigned: {icon: 'checkCircle', color: colors.accent},
  role_revoked: {icon: 'person', color: colors.textMuted},
  server_created: {icon: 'dns', color: colors.accent},
  server_updated: {icon: 'edit', color: colors.accent},
  server_deleted: {icon: 'delete', color: colors.danger},
  ownership_transfer_requested: {icon: 'swap', color: colors.warning},
  ownership_transfer_accepted: {icon: 'swap', color: colors.success},
  ownership_transfer_rejected: {icon: 'swap', color: colors.danger},
  blocked_words_updated: {icon: 'formatClear', color: colors.warning},
  channel_created: {icon: 'channelText', color: colors.accent},
  channel_updated: {icon: 'edit', color: colors.accent},
  channel_deleted: {icon: 'delete', color: colors.danger},
  channel_permissions_overridden: {icon: 'lock', color: colors.warning},
  category_created: {icon: 'folder', color: colors.accent},
  category_updated: {icon: 'edit', color: colors.accent},
  category_deleted: {icon: 'delete', color: colors.danger},
  message_deleted: {icon: 'message', color: colors.danger},
  report_created: {icon: 'flag', color: colors.textMuted},
  report_resolved: {icon: 'gavel', color: colors.accent},
  report_resolved_with_actions: {icon: 'gavel', color: colors.accent},
  invitation_generated: {icon: 'link', color: colors.accent},
  invitation_revoked: {icon: 'linkOff', color: colors.danger},
  invitation_used: {icon: 'link', color: colors.success},
  emoji_uploaded: {icon: 'emoji', color: colors.accent},
  emoji_deleted: {icon: 'delete', color: colors.danger},
  server_icon_updated: {icon: 'edit', color: colors.accent},
  server_icon_removed: {icon: 'delete', color: colors.danger},
};

/** Verbo en tercera persona para cada sanción, para leer "actor hizo X sobre target". */
const SANCTION_LABELS: Record<
  Extract<ModerationAuditAction, 'ban' | 'unban' | 'kick' | 'mute' | 'unmute'>,
  string
> = {
  ban: 'baneó a',
  unban: 'desbaneó a',
  kick: 'expulsó a',
  mute: 'silenció a',
  unmute: 'levantó el silencio a',
};

function describeServerUpdate(entry: ModerationAuditEntry): string {
  const changes: string[] = [];
  if (entry.oldName !== entry.newName) {
    changes.push(`nombre "${entry.oldName ?? ''}" → "${entry.newName ?? ''}"`);
  }
  if (entry.oldDescription !== entry.newDescription) {
    changes.push('descripción');
  }
  if (entry.oldDefaultRoleId !== entry.newDefaultRoleId) {
    changes.push('rol por defecto');
  }
  return changes.length > 0
    ? `@${entry.actor} actualizó el servidor (${changes.join(', ')})`
    : `@${entry.actor} actualizó el servidor`;
}

function describeReportResolution(entry: ModerationAuditEntry): string {
  const status = entry.reportStatus ? ` como ${entry.reportStatus}` : '';
  const actions = entry.actionsTaken
    ? ` con acciones: ${entry.actionsTaken}`
    : '';
  return `@${entry.actor} resolvió el reporte #${entry.reportId ?? ''}${status}${actions}`;
}

/**
 * Arma la frase de una entrada. Las acciones desconocidas se muestran de forma genérica para que
 * un valor nuevo del servidor no rompa el registro.
 */
export function describeEntry(entry: ModerationAuditEntry): string {
  const target = entry.target ?? entry.targetUsername;

  switch (entry.action) {
    case 'ban':
    case 'unban':
    case 'kick':
    case 'mute':
    case 'unmute':
      return `@${entry.actor} ${SANCTION_LABELS[entry.action]} @${target}`;
    case 'role_created':
      return `@${entry.actor} creó el rol "${entry.roleName}"`;
    case 'role_updated':
      return `@${entry.actor} actualizó el rol "${entry.roleName}"`;
    case 'role_deleted':
      return `@${entry.actor} eliminó el rol "${entry.roleName}"`;
    case 'role_assigned':
      return `@${entry.actor} asignó el rol "${entry.roleName}" a @${target}`;
    case 'role_revoked':
      return `@${entry.actor} quitó el rol "${entry.roleName}" a @${target}`;
    case 'server_created':
      return `@${entry.actor} creó el servidor`;
    case 'server_updated':
      return describeServerUpdate(entry);
    case 'server_deleted':
      return `@${entry.actor} eliminó el servidor`;
    case 'ownership_transfer_requested':
      return `@${entry.actor} solicitó transferir la propiedad a @${target}`;
    case 'ownership_transfer_accepted':
      return `@${entry.actor} aceptó la transferencia de propiedad de @${target}`;
    case 'ownership_transfer_rejected':
      return `@${entry.actor} rechazó la transferencia de propiedad de @${target}`;
    case 'blocked_words_updated':
      return entry.wordsCount === null
        ? `@${entry.actor} actualizó las palabras prohibidas`
        : `@${entry.actor} actualizó las palabras prohibidas (${entry.wordsCount} palabras)`;
    case 'channel_created':
      return `@${entry.actor} creó el canal "${entry.target}"`;
    case 'channel_updated':
      return `@${entry.actor} actualizó el canal "${entry.target}"`;
    case 'channel_deleted':
      return `@${entry.actor} eliminó el canal "${entry.target}"`;
    case 'channel_permissions_overridden':
      return `@${entry.actor} cambió los permisos del canal "${entry.target}"`;
    case 'category_created':
      return `@${entry.actor} creó la categoría "${entry.target}"`;
    case 'category_updated':
      return `@${entry.actor} actualizó la categoría "${entry.target}"`;
    case 'category_deleted':
      return `@${entry.actor} eliminó la categoría "${entry.target}"`;
    case 'message_deleted':
      return `@${entry.actor} eliminó un mensaje`;
    case 'report_created':
      return `@${entry.actor} creó el reporte #${entry.reportId ?? ''} sobre ${entry.target}`;
    case 'report_resolved':
    case 'report_resolved_with_actions':
      return describeReportResolution(entry);
    case 'invitation_generated':
      return `@${entry.actor} generó una invitación`;
    case 'invitation_revoked':
      return `@${entry.actor} revocó una invitación`;
    case 'invitation_used':
      return `@${entry.actor} usó una invitación`;
    case 'emoji_uploaded':
      return `@${entry.actor} subió un emoji`;
    case 'emoji_deleted':
      return `@${entry.actor} eliminó un emoji`;
    case 'server_icon_updated':
      return `@${entry.actor} cambió el ícono del servidor`;
    case 'server_icon_removed':
      return `@${entry.actor} quitó el ícono del servidor`;
    default:
      // El servidor puede agregar acciones nuevas: se muestran sin romper la vista.
      return `@${entry.actor} ejecutó la acción "${entry.action as string}"`;
  }
}

/**
 * Pestaña "Registro de auditoría" de los ajustes del servidor: lista las acciones de moderación
 * con quién las hizo, sobre qué y cuándo. Solo lectura.
 */
export function AuditLogContent({
  serverId,
  repository,
  testID,
}: AuditLogContentProps) {
  const {entries, isLoading, isLoadingMore, hasMore, error, reload, loadMore} =
    useAuditLogViewModel({serverId, repository});
  const {showToast} = useToast();

  useEffect(() => {
    void reload();
  }, [reload]);

  useEffect(() => {
    if (error) {
      showToast({message: error, testID: 'audit-log-error'});
    }
  }, [error, showToast]);

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="settings-audit-log-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}>
        <Text variant="title" style={styles.contentTitle}>
          Registro de auditoría
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Historial de las sanciones y acciones de moderación del servidor, con
          quién las ejecutó, sobre qué y cuándo.
        </Text>

        <View style={styles.section}>
          <Text variant="label">ACCIONES RECIENTES</Text>
          {isLoading ? (
            <ActivityIndicator
              accessibilityLabel="Cargando registro de auditoría"
              color={colors.accent}
            />
          ) : entries.length === 0 ? (
            <Text variant="muted">No hay acciones registradas.</Text>
          ) : (
            entries.map(entry => {
              const visual = ACTION_VISUALS[entry.action] ?? {
                icon: 'history' as IconName,
                color: colors.textMuted,
              };
              return (
                <View
                  key={entry.id}
                  style={styles.entryRow}
                  testID={`audit-entry-${entry.id}`}>
                  <View
                    style={[styles.entryIcon, {borderColor: visual.color}]}
                    testID={`audit-entry-icon-${entry.id}`}>
                    <Icon
                      name={visual.icon}
                      color={visual.color}
                      width={18}
                      height={18}
                    />
                  </View>
                  <View style={styles.entryBody}>
                    <Text variant="body" style={styles.entryText}>
                      {describeEntry(entry)}
                    </Text>
                    <Text variant="hint">
                      {new Date(entry.createdAt).toLocaleString()}
                    </Text>
                  </View>
                </View>
              );
            })
          )}
          {!isLoading && hasMore ? (
            isLoadingMore ? (
              <ActivityIndicator
                accessibilityLabel="Cargando más acciones"
                color={colors.accent}
                testID="audit-log-loading-more"
              />
            ) : (
              <SecondaryButton
                title="Cargar más"
                onPress={() => void loadMore()}
                testID="audit-log-load-more"
              />
            )
          ) : null}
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
    // El indicador de scroll se superpone al borde derecho; este margen evita que
    // las tarjetas queden debajo de la barra (mismo arreglo en Bloqueadas).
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
  },
  entryRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.sm,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
  },
  entryIcon: {
    width: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  entryBody: {
    flex: 1,
    gap: spacing.xs,
  },
  entryText: {
    fontWeight: '700',
  },
});
