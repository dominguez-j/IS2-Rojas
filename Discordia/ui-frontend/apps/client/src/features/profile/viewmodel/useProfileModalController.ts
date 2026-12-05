import {useCallback, useEffect, useLayoutEffect, useRef, useState} from 'react';

import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {
  USER_ALIAS_MAX_LENGTH,
  USER_DESCRIPTION_MAX_LENGTH,
  isValidUserAlias,
  useToast,
  type UserProfileViewModel,
} from '@discordia/design-system';

import {
  defaultStatusOption,
  statusOptionForState,
  statusOptions,
} from '../model/profileStatus';

export type ProfileFieldName = 'alias' | 'description';

/** Mantiene el borrador de edición separado del perfil confirmado por el servidor. */
export function useProfileModalController(
  viewModel: UserProfileViewModel,
  visible: boolean,
  onClose: () => void,
) {
  const {
    userProfile,
    savedStatusText,
    selectedAvatar,
    avatarRemovalPending,
    error,
    clearError,
  } = viewModel;
  const {showToast} = useToast();
  const openRevision = useRef(0);
  const [saveFeedback, setSaveFeedback] = useState<{
    message: string;
    tone: 'success' | 'error';
  } | null>(null);
  // Los errores del modal se muestran en su propio FeedbackToast: el global
  // queda debajo del Modal de React Native (portal con zIndex 9999 en web).
  const showError = useCallback(
    (message: string) => setSaveFeedback({message, tone: 'error'}),
    [],
  );
  const dismissSaveFeedback = useCallback(() => {
    setSaveFeedback(null);
    clearError();
  }, [clearError]);
  useEffect(
    () => () => {
      openRevision.current += 1;
    },
    [],
  );
  const hydratedRevision = useRef(viewModel.profileRevision);
  const [editingField, setEditingField] = useState<ProfileFieldName | null>(
    null,
  );
  const [emojiPickerOpen, setEmojiPickerOpen] = useState(false);
  const [selectedStatus, setSelectedStatus] = useState(
    statusOptionForState(userProfile?.state).label,
  );
  const [committedStatus, setCommittedStatus] = useState(
    statusOptionForState(userProfile?.state).label,
  );
  const [editColor, setEditColor] = useState(
    userProfile?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
  );
  const [colorDialogOpen, setColorDialogOpen] = useState(false);
  const [draftColor, setDraftColor] = useState(editColor);
  const [editValues, setEditValues] = useState({
    alias: userProfile?.alias ?? '',
    description: userProfile?.description ?? '',
  });

  useLayoutEffect(() => {
    if (!userProfile || hydratedRevision.current === viewModel.profileRevision)
      return;
    hydratedRevision.current = viewModel.profileRevision;
    setEditValues({
      alias: userProfile.alias,
      description: userProfile.description,
    });
    const status = statusOptionForState(userProfile.state).label;
    setCommittedStatus(status);
    setSelectedStatus(status);
    const color = userProfile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR;
    setEditColor(color);
    setDraftColor(color);
    setEditingField(null);
    setColorDialogOpen(false);
  }, [userProfile, viewModel.profileRevision]);

  const nextStatus = statusOptionForState(userProfile?.state).label;
  if (nextStatus !== committedStatus) {
    setCommittedStatus(nextStatus);
    setSelectedStatus(nextStatus);
  }

  // El error del ViewModel se muestra como feedback derivado: no hace falta
  // copiarlo a estado ni disparar renders extra desde un efecto.
  const feedback =
    saveFeedback ?? (error ? {message: error, tone: 'error' as const} : null);

  const startEditing = (field: ProfileFieldName, value: string) => {
    setEditingField(field);
    setEditValues(previous => ({...previous, [field]: value}));
  };

  const handleChange = (field: ProfileFieldName, value: string) => {
    setEditValues(previous => ({
      ...previous,
      [field]: value.slice(
        0,
        field === 'alias' ? USER_ALIAS_MAX_LENGTH : USER_DESCRIPTION_MAX_LENGTH,
      ),
    }));
  };

  const aliasInvalid = !isValidUserAlias(editValues.alias);
  const descriptionInvalid = editValues.description.includes('\0');
  const validColor = /^#[0-9a-fA-F]{6}$/.test(editColor);
  const selectedOption =
    statusOptions.find(option => option.label === selectedStatus) ??
    defaultStatusOption;

  const hasChanges =
    Boolean(userProfile) &&
    !aliasInvalid &&
    !descriptionInvalid &&
    validColor &&
    (editValues.alias !== userProfile?.alias ||
      editValues.description !== userProfile?.description ||
      selectedStatus !== nextStatus ||
      selectedAvatar !== null ||
      viewModel.editedAvatarCrop !== null ||
      avatarRemovalPending ||
      editColor.toUpperCase() !==
        (
          userProfile?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR
        ).toUpperCase() ||
      userProfile?.statusText !== savedStatusText);

  const saveRequested = useRef(false);
  const handleSave = async () => {
    if (
      !userProfile ||
      !hasChanges ||
      viewModel.saving ||
      saveRequested.current
    )
      return;
    saveRequested.current = true;
    const revision = openRevision.current;
    try {
      const saved = await viewModel.saveProfile(
        {
          username: userProfile.username,
          alias: editValues.alias,
          description: editValues.description,
          state: selectedOption.state,
          fallbackColor: editColor.toUpperCase(),
        },
        message => {
          if (revision === openRevision.current)
            setSaveFeedback({message, tone: 'error'});
          else
            showToast({
              message,
              testID: 'profile-error-toast',
              instantDismiss: true,
            });
        },
      );
      if (saved && revision === openRevision.current) {
        setEditingField(null);
        setEmojiPickerOpen(false);
      }
    } finally {
      saveRequested.current = false;
    }
  };

  const openColorDialog = () => {
    setDraftColor(editColor);
    setColorDialogOpen(true);
  };
  const cancelColorDialog = () => {
    setDraftColor(editColor);
    setColorDialogOpen(false);
  };
  const confirmColorDialog = () => {
    setEditColor(draftColor);
    setColorDialogOpen(false);
  };

  const handleClose = () => {
    openRevision.current += 1;
    dismissSaveFeedback();
    setEditValues({
      alias: userProfile?.alias ?? '',
      description: userProfile?.description ?? '',
    });
    setSelectedStatus(nextStatus);
    setEditColor(userProfile?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR);
    setDraftColor(userProfile?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR);
    setColorDialogOpen(false);
    setEditingField(null);
    setEmojiPickerOpen(false);
    viewModel.revertAvatar();
    viewModel.revertStatusText();
    viewModel.cancelPendingActions();
    onClose();
  };

  const handlePickImage = async () => {
    const revision = openRevision.current;
    const result = await viewModel.pickAvatar();
    if (revision !== openRevision.current) return undefined;
    if (result.ok || result.reason === 'canceled') return result;
    const message =
      result.reason === 'file-too-large'
        ? 'La imagen no puede superar los 5 MB.'
        : result.reason === 'empty-file'
          ? 'La imagen seleccionada está vacía.'
          : result.reason === 'dimensions-too-large'
            ? 'La imagen puede tener hasta 8192 píxeles por lado y 15 millones de píxeles en total.'
            : 'Elegí una imagen PNG, JPG o WEBP válida.';
    showError(message);
    return result;
  };

  return {
    editingField,
    setEditingField,
    emojiPickerOpen,
    setEmojiPickerOpen,
    selectedStatus,
    setSelectedStatus,
    editColor,
    editValues,
    colorDialogOpen,
    draftColor,
    setDraftColor,
    openColorDialog,
    cancelColorDialog,
    confirmColorDialog,
    aliasInvalid,
    descriptionInvalid,
    hasChanges: hasChanges && !viewModel.saving,
    statusColor: selectedOption.color,
    startEditing,
    handleChange,
    handleSave,
    handleClose,
    handlePickImage,
    saveFeedback: feedback,
    dismissSaveFeedback,
    showError,
  };
}
