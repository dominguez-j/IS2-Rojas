import {useCallback, useEffect, useRef, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {
  ModerationReport,
  ModerationReportGroup,
  ReportTargetType,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

type ReportsViewModelInput = {
  serverId: string;
  repository: ServerRepository;
};

type ResolveAction =
  | {type: 'resolve_only'}
  | {type: 'mute'; durationSeconds: number}
  | {type: 'ban'; reason: string}
  | {type: 'kick'; reason: string}
  | {
      type: 'delete_message';
      channelId?: string;
      messageId?: string;
      targetUsername?: string;
      durationSeconds?: number;
    }
  | {
      type: 'delete_message_and_mute';
      channelId?: string;
      messageId?: string;
      targetUsername?: string;
      durationSeconds?: number;
    };

/**
 * Reportes de moderación del servidor: carga los pendientes y permite
 * resolverlos o descartarlos. Los resueltos se sacan de la lista pendiente al
 * instante, igual que en los bans.
 */
export function useReportsViewModel({
  serverId,
  repository,
}: ReportsViewModelInput) {
  const [reports, setReports] = useState<ModerationReport[]>([]);
  const [groups, setGroups] = useState<ModerationReportGroup[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [pendingAction, setPendingAction] = useState<number | null>(null);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const clearError = useCallback(() => setError(null), []);

  const removeResolvedGroup = useCallback(
    (reportId: number) => {
      const resolvedReport = reports.find(report => report.id === reportId);
      if (!resolvedReport) {
        setReports(current => current.filter(report => report.id !== reportId));
        return;
      }

      setReports(current =>
        current.filter(
          report =>
            report.targetType !== resolvedReport.targetType ||
            report.targetRef !== resolvedReport.targetRef,
        ),
      );
      setGroups(current =>
        current.filter(
          group =>
            group.targetType !== resolvedReport.targetType ||
            group.targetRef !== resolvedReport.targetRef,
        ),
      );
    },
    [reports],
  );

  const load = useCallback(async () => {
    try {
      const [list, grouped] = await Promise.all([
        repository.listReports(serverId),
        repository.listReportsGrouped?.(serverId) ??
          repository.listReports(serverId).then(reportsList =>
            reportsList.map(report => ({
              targetType: report.targetType,
              targetRef: report.targetRef,
              pendingCount: report.status === 'pending' ? 1 : 0,
              historicalCount: report.status === 'pending' ? 0 : 1,
              recentReports: [report],
            })),
          ),
      ]);
      if (mountedRef.current) {
        setReports(list);
        setGroups(grouped);
        setError(null);
        setIsLoading(false);
      }
    } catch (caught) {
      if (mountedRef.current) {
        setError(
          caught instanceof MemberModerationError
            ? caught.message
            : 'No se pudieron cargar los reportes. Intentá de nuevo.',
        );
        setIsLoading(false);
      }
    }
  }, [repository, serverId]);

  const resolve = useCallback(
    async (reportId: number, status: 'resolved' | 'dismissed') => {
      setPendingAction(reportId);
      setError(null);
      try {
        await repository.resolveReport(serverId, reportId, status);
        if (mountedRef.current) {
          removeResolvedGroup(reportId);
        }
      } catch (caught) {
        if (mountedRef.current) {
          setError(
            caught instanceof MemberModerationError
              ? caught.message
              : 'No se pudo actualizar el reporte. Intentá de nuevo.',
          );
        }
      } finally {
        if (mountedRef.current) {
          setPendingAction(null);
        }
      }
    },
    [removeResolvedGroup, repository, serverId],
  );

  const resolveWithAction = useCallback(
    async (
      reportId: number,
      action: ResolveAction,
      targetType?: ReportTargetType,
    ) => {
      setPendingAction(reportId);
      setError(null);
      try {
        // Convertir la acción a los parámetros del backend
        const isUserTarget = targetType === 'user';
        const params = {
          status: 'resolved' as const,
          deleteMessage:
            action.type === 'delete_message' ||
            action.type === 'delete_message_and_mute',
          channelId:
            action.type === 'delete_message' ||
            action.type === 'delete_message_and_mute'
              ? action.channelId
              : undefined,
          messageId:
            action.type === 'delete_message' ||
            action.type === 'delete_message_and_mute'
              ? action.messageId
              : undefined,
          targetUsername:
            action.type === 'delete_message_and_mute'
              ? action.targetUsername
              : undefined,
          muteUser:
            action.type === 'mute' || action.type === 'delete_message_and_mute',
          muteDurationSeconds:
            action.type === 'mute' || action.type === 'delete_message_and_mute'
              ? action.durationSeconds
              : undefined,
          muteReason: undefined,
          banUser: (action.type === 'ban' && isUserTarget) || false,
          banReason: action.type === 'ban' ? action.reason : undefined,
          kickUser: (action.type === 'kick' && isUserTarget) || false,
          kickReason: action.type === 'kick' ? action.reason : undefined,
        };

        if (!repository.resolveReportWithActions) {
          throw new MemberModerationError(
            'Esta acción de moderación no está disponible.',
          );
        }
        await repository.resolveReportWithActions(serverId, reportId, params);
        if (mountedRef.current) {
          removeResolvedGroup(reportId);
        }
        return true;
      } catch (caught) {
        if (mountedRef.current) {
          setError(
            caught instanceof MemberModerationError
              ? caught.message
              : 'No se pudo resolver el reporte con la acción. Intentá de nuevo.',
          );
        }
        return false;
      } finally {
        if (mountedRef.current) {
          setPendingAction(null);
        }
      }
    },
    [removeResolvedGroup, repository, serverId],
  );

  return {
    reports,
    groups,
    isLoading,
    error,
    clearError,
    pendingAction,
    resolve,
    resolveWithAction,
    reload: load,
  };
}
