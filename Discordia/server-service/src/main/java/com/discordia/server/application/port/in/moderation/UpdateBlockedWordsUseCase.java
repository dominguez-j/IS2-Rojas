package com.discordia.server.application.port.in.moderation;

import com.discordia.server.application.command.moderation.UpdateBlockedWordsCommand;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;

/**
 * Reemplaza la lista de palabras prohibidas de un servidor; exige {@code manage_messages} o ser
 * propietario.
 */
public interface UpdateBlockedWordsUseCase {

  List<ServerBlockedWord> execute(UpdateBlockedWordsCommand command, String requesterUsername);
}
