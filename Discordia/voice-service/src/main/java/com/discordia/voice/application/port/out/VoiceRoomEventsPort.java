package com.discordia.voice.application.port.out;

import java.util.UUID;

/**
 * Aviso de que cambió quién está conectado a un canal de voz. Es best-effort: si se pierde, el
 * cliente se pone al día con el sondeo lento de participantes.
 */
public interface VoiceRoomEventsPort {

  void participantsChanged(UUID serverId, UUID channelId);
}
