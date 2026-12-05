package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;
import java.util.UUID;

/** Palabras prohibidas de un servidor: lista plana sin vigencia ni historial. */
public interface BlockedWordRepositoryPort {

  /** Palabras actuales del servidor, en orden alfabético. */
  List<ServerBlockedWord> findByServerId(UUID serverId);

  /** Reemplaza la lista completa: borra las actuales e inserta las nuevas. */
  void replace(UUID serverId, List<ServerBlockedWord> words);
}
