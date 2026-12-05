package com.discordia.bis.application.port.out;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Programa funciones locales; no persiste trabajos ni coordina otras instancias. */
public interface PeriodicScheduler {
  /**
   * Primera ejecución disponible inmediatamente, luego espera el período tras cada finalización. Un
   * registro no se solapa consigo mismo. Un RuntimeException no detiene futuros ciclos.
   *
   * @param task función no nula, sin argumentos ni retorno; no debe esperar efectos I/O del lote
   * @param period espera positiva de al menos un milisegundo
   * @return registro que permite cancelar próximas ejecuciones sin interrumpir la actual
   * @throws IllegalArgumentException si los parámetros no son válidos
   */
  Registration schedule(Runnable task, Duration period);

  /**
   * Incluye un grupo en el ciclo compartido de recuperación. Cada vuelta toma un lote por grupo.
   *
   * @param executor capacidad que debe reservarse antes de acceder a la base
   * @param begin crea el trabajo de la ventana y mantiene su cursor entre lotes
   * @return registro cancelable del grupo
   */
  Registration scheduleRecovery(TaskExecutor executor, Supplier<BooleanSupplier> begin);

  /**
   * Programa una señal local de una sola ejecución, sin bloquear al invocador.
   *
   * @param task callback breve y no nulo
   * @param delay demora no negativa
   * @return si el scheduler aceptó la señal
   */
  boolean scheduleOnce(Runnable task, Duration delay);

  /** Propiedad de una programación local; su cierre es idempotente. */
  interface Registration extends AutoCloseable {
    /** Cancela futuras ejecuciones; una ejecución ya iniciada puede terminar. */
    @Override
    void close();
  }
}
