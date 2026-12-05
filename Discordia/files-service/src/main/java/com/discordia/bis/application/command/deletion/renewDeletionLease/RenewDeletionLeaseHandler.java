package com.discordia.bis.application.command.deletion.renewDeletionLease;

import com.discordia.bis.application.result.MutationResult;

/** Renovación durable de reserva de baja. */
public interface RenewDeletionLeaseHandler {
  /**
   * Exige reclamo y duración positiva; renueva con reloj PostgreSQL solo si el token/plazo siguen
   * vigentes.
   *
   * @param command entrada validada de la operación, no nula
   * @return si consiguió renovar
   */
  MutationResult handle(RenewDeletionLease command);
}
