import {useCallback, useEffect, useMemo} from 'react';

import {FormModal, useToast} from '@discordia/design-system';

import type {CreateServerRepository} from '../model/CreateServerRepository';
import type {ServerIconImage} from '../../serverIcons/model/ServerIconModel';
import type {ServerIconRepository} from '../../serverIcons/model/ServerIconRepository';
import {notifyServerIconChanged} from '../../serverIcons/model/serverIconChanges';
import {uploadServerIcon} from '../../serverIcons/model/uploadServerIcon';
import {showServerIconPreview} from '../../serverIcons/model/serverIconPreviews';
import {useCreateServerViewModel} from '../viewmodel/useCreateServerViewModel';
import {CreateServerForm} from '../../createServer/view/components/CreateServerForm';

export function CreateServerScreen({
  repository,
  iconRepository,
  username,
  onCreated,
  onCancel,
}: {
  repository: CreateServerRepository;
  /** Sin repositorio de íconos el formulario no ofrece elegir una imagen. */
  iconRepository?: ServerIconRepository | null;
  username?: string | null;
  onCreated?: () => void;
  onCancel?: () => void;
}) {
  const {submitError, setSubmitError} = useCreateServerViewModel();
  const {showToast} = useToast();

  const handleCreated = useCallback(() => {
    showToast({
      tone: 'success',
      message: '¡Servidor creado correctamente!',
      testID: 'create-server-success-toast',
    });
    onCreated?.();
  }, [onCreated, showToast]);

  // El servidor ya está creado: un problema con el ícono se avisa aparte, sin deshacer nada.
  const uploadIcon = useMemo(() => {
    if (!iconRepository) return undefined;
    return async (
      serverId: string,
      image: ServerIconImage,
      previewUri: string,
    ) => {
      const preview = username
        ? showServerIconPreview(
            username,
            serverId,
            previewUri,
            image.crop,
            image.blob,
          )
        : null;
      const reportFailure = (message: string) => {
        preview?.clear();
        showToast({message, testID: 'create-server-icon-error'});
      };
      const result = await uploadServerIcon(
        iconRepository,
        serverId,
        image,
        uploadId => {
          preview?.approve(uploadId);
          notifyServerIconChanged(serverId);
        },
        reportFailure,
      );
      if (result.status === 'failed') {
        reportFailure(result.message);
      } else if (result.status === 'pending') {
        showToast({
          tone: 'success',
          message:
            'Estamos validando la imagen. El ícono se actualiza en unos segundos.',
          testID: 'create-server-icon-pending',
        });
      }
    };
  }, [iconRepository, showToast, username]);

  const handleErrorDismiss = useCallback(() => {
    setSubmitError(null);
  }, [setSubmitError]);

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'create-server-submit-error',
        onDismiss: handleErrorDismiss,
      });
    }
  }, [handleErrorDismiss, showToast, submitError]);

  return (
    <>
      <FormModal
        closeLabel="Cerrar creación de servidor"
        onClose={onCancel}
        testID="create-server-modal">
        <CreateServerForm
          repository={repository}
          uploadIcon={uploadIcon}
          onCreated={handleCreated}
          setSubmitError={setSubmitError}
          onCancel={onCancel}
        />
      </FormModal>
    </>
  );
}
