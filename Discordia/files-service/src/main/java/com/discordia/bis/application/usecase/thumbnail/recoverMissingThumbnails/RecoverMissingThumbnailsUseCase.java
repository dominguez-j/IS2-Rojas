package com.discordia.bis.application.usecase.thumbnail.recoverMissingThumbnails;

import com.discordia.bis.application.model.valueObject.TaskClaim;

/** Recorre aprobaciones en páginas y admite TNs; nunca las reclama ni ejecuta. */
public interface RecoverMissingThumbnailsUseCase {
  /**
   * @param claim reclamo RECOVER_MISSING_THUMBNAILS con token y lease vigentes
   * @return cantidad de tareas TN creadas por esta ejecución; detiene trabajo al perder el reclamo
   */
  int handle(TaskClaim claim);
}
