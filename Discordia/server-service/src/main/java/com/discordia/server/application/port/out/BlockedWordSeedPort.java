package com.discordia.server.application.port.out;

import java.util.UUID;

/** Registra qué servidores ya recibieron la lista inicial de la librería. */
public interface BlockedWordSeedPort {

  boolean wasApplied(UUID serverId);

  void markApplied(UUID serverId);
}
