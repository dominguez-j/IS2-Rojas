package com.discordia.server.domain.model;

/** Estado de un intento de carga del ícono de un servidor. */
public enum ServerIconStatus {
  /** Esperando el archivo o su validación. */
  PENDING,
  /** Aprobado y copiado al bucket validado; si además está seleccionado, es el ícono vigente. */
  APPROVED,
  /** El servicio de imágenes rechazó el archivo. */
  REJECTED,
  /** El archivo no llegó antes de que venciera la URL de carga. */
  EXPIRED,
  /** Se dejó de esperar: el ícono se quitó mientras la carga estaba pendiente. */
  CANCELLED,
  /** Estuvo aprobado pero ya no se usa: lo reemplazó otro, se quitó o quedó atrasado. */
  DISCARDED
}
