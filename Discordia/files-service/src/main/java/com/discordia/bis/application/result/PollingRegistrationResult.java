package com.discordia.bis.application.result;

import com.discordia.bis.application.port.out.PeriodicScheduler;

/** Registro local cancelable; cerrar no borra trabajos ni interrumpe una operación en vuelo. */
public record PollingRegistrationResult(PeriodicScheduler.Registration registration)
    implements AutoCloseable {
  @Override
  public void close() {
    registration.close();
  }
}
