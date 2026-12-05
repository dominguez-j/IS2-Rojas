package com.discordia.user.domain.model.valueObject;

/** Estado visible del intento; EXPIRED no equivale a borrado físico confirmado. */
public enum AvatarUploadStatus {
  /** Autorización registrada que todavía no recibió un resultado y no fue cancelada. */
  UNCONFIRMED,
  /** Imagen aprobada seleccionada como avatar vigente del perfil. */
  VALID,
  /** Intento descartado, reemplazado o cancelado; el motivo y cancelledAt precisan la causa. */
  EXPIRED,
  /** Resultado concluyente de contenido inválido; la limpieza se solicita asincrónicamente. */
  REJECTED
}
