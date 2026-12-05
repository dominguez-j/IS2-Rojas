package com.discordia.bis.domain.model.valueObject;

/**
 * Decisión de contenido de una imagen según las comprobaciones de BIS. No expresa el progreso de la
 * entrega, los fallos técnicos ni el estado de copia o publicación.
 */
public enum ValidationOutcome {
  /**
   * La inspección aceptó el tamaño y la firma, estructura y cabeceras del formato real
   * PNG/JPEG/WebP. No acredita antivirus ni decodificación completa de píxeles. La decisión por sí
   * sola no demuestra que se haya promovido la imagen o consolidado y publicado el resultado: esos
   * pasos pertenecen al flujo de aplicación.
   */
  APPROVED,
  /**
   * Una comprobación de contenido concluyente rechazó la imagen y conserva un código de motivo; no
   * se promueve. Un fallo de infraestructura no produce este valor. Al consolidar el rechazo se
   * genera su evento outbox, pero BIS no elimina el archivo por esta decisión sola: la baja
   * requiere un comando del servicio de perfiles.
   */
  REJECTED
}
