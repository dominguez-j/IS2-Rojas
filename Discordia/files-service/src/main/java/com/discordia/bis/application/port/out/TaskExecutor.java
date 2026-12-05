package com.discordia.bis.application.port.out;

/** Capacidad local de ejecución; no sustituye los tokens y reservas PostgreSQL. */
public interface TaskExecutor {
  /**
   * Adquiere sin esperar la capacidad libre; cerrado devuelve capacidad cero.
   *
   * @return reserva no nula, propiedad del invocador, que debe cerrarse siempre
   */
  Capacity reserve();

  /** Permisos de un lote; no compartir esta reserva entre invocadores. */
  interface Capacity extends AutoCloseable {
    /**
     * @return cantidad adquirida inicialmente, posiblemente cero
     */
    int size();

    /**
     * Transfiere un permiso a una función, sin esperar su finalización. La implementación libera el
     * permiso al terminar incluso ante errores.
     *
     * @param task función no nula que ejecutará un reclamo durable
     * @throws RuntimeException si no puede aceptarla; conserva el permiso para close()
     */
    void execute(Runnable task);

    /** Devuelve solo permisos no transferidos; idempotente, no cancela trabajos aceptados. */
    @Override
    void close();
  }
}
