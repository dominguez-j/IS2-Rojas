import type {ChatMessage} from '../model/ServerModel';
import {ConfirmDeleteMessageModal} from './ConfirmDeleteMessageModal';
import {ConfirmDeleteModal} from './components/ConfirmDeleteModal';
import type {ConfirmDeleteTarget} from './components/ConfirmDeleteModal';
import {ReportModal} from './components/ReportModal';
import type {ReportTarget} from '../viewmodel/useReportModal';
import {EditCategoryModal} from './EditCategoryModal';

type ServerWorkspaceModalsProps = {
  categoryToEdit: {id: string; name: string} | null;
  onCategoryEditCancel: () => void;
  onCategorySave: (input: {name?: string}) => Promise<void>;
  onCategorySaved: () => void;
  deleteTarget: ConfirmDeleteTarget | null;
  deleteError: string | null;
  onDeleteErrorDismiss: () => void;
  deleting: boolean;
  onDeleteConfirm: () => void;
  onDeleteCancel: () => void;
  messageToDelete: ChatMessage | null;
  messageDeleteError: string | null;
  onMessageDeleteErrorDismiss: () => void;
  deletingMessage: boolean;
  onMessageDeleteConfirm: () => void;
  onMessageDeleteCancel: () => void;
  reportTarget: ReportTarget | null;
  reportReason: string;
  onReportReasonChange: (text: string) => void;
  reportSubmitting: boolean;
  reportError: string | null;
  onReportSubmit: () => void | Promise<void>;
  onReportCancel: () => void;
};

/** Modales cuyo estado y acciones pertenecen al workspace del servidor. */
export function ServerWorkspaceModals({
  categoryToEdit,
  onCategoryEditCancel,
  onCategorySave,
  onCategorySaved,
  deleteTarget,
  deleteError,
  onDeleteErrorDismiss,
  deleting,
  onDeleteConfirm,
  onDeleteCancel,
  messageToDelete,
  messageDeleteError,
  onMessageDeleteErrorDismiss,
  deletingMessage,
  onMessageDeleteConfirm,
  onMessageDeleteCancel,
  reportTarget,
  reportReason,
  onReportReasonChange,
  reportSubmitting,
  reportError,
  onReportSubmit,
  onReportCancel,
}: ServerWorkspaceModalsProps) {
  return (
    <>
      <EditCategoryModal
        key={categoryToEdit?.id ?? 'edit-category-none'}
        category={categoryToEdit}
        onCancel={onCategoryEditCancel}
        onSave={onCategorySave}
        onSaved={onCategorySaved}
      />
      <ConfirmDeleteModal
        target={deleteTarget}
        error={deleteError}
        isDeleting={deleting}
        onConfirm={onDeleteConfirm}
        onCancel={onDeleteCancel}
        onErrorDismiss={onDeleteErrorDismiss}
      />
      <ConfirmDeleteMessageModal
        message={messageToDelete}
        error={messageDeleteError}
        isDeleting={deletingMessage}
        onConfirm={onMessageDeleteConfirm}
        onCancel={onMessageDeleteCancel}
        onErrorDismiss={onMessageDeleteErrorDismiss}
      />
      <ReportModal
        target={reportTarget}
        reason={reportReason}
        onChangeReason={onReportReasonChange}
        submitting={reportSubmitting}
        error={reportError}
        onSubmit={onReportSubmit}
        onCancel={onReportCancel}
      />
    </>
  );
}
