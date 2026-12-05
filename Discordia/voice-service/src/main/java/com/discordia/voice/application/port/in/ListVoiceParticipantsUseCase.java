package com.discordia.voice.application.port.in;

import com.discordia.voice.domain.model.VoiceParticipant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ListVoiceParticipantsUseCase {

  /** Participantes por canal de voz del servidor, en el orden de los canales. */
  Map<UUID, List<VoiceParticipant>> participants(UUID serverId, String accessToken);
}
