package com.discordia.server.application.port.in.moderation;

import com.discordia.server.application.command.moderation.GetBlockedWordsCommand;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;

/**
 * Lista las palabras prohibidas de un servidor; exige {@code manage_messages} o ser propietario.
 */
public interface GetBlockedWordsUseCase {

  List<ServerBlockedWord> execute(GetBlockedWordsCommand command, String requesterUsername);
}
