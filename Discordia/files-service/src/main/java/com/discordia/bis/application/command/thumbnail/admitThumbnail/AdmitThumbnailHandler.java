package com.discordia.bis.application.command.thumbnail.admitThumbnail;

import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;

/** Guarda snapshot y tarea en la transacción exterior, bajo el lock del upload. */
public interface AdmitThumbnailHandler {
  /**
   * @param admission fuentes exactas de una aprobación comprobada, no nula
   * @return true si creó snapshot y tarea; false si el snapshot ya existía o generación está
   *     apagada
   * @throws com.discordia.bis.application.exception.MessageConflict si el registro contradice las
   *     fuentes
   */
  boolean handle(ThumbnailAdmission admission);
}
