package com.discordia.user.application.port.in;

/** Consulta si existe una cuenta activa con un username. */
public interface CheckUserExistsUseCase {
  boolean execute(String username);
}
