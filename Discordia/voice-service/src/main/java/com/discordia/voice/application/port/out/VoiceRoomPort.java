package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.domain.model.VoiceParticipant;
import java.util.List;
import java.util.Map;

/** Salas de audio en tiempo real (LiveKit). */
public interface VoiceRoomPort {

  /** Habilita al usuario a entrar a esa sala, y solo a esa. */
  VoiceAccess grantAccess(String roomName, String username);

  /** Participantes de cada sala abierta; las salas sin nadie no aparecen. */
  Map<String, List<VoiceParticipant>> participants(List<String> roomNames);
}
