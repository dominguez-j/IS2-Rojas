package com.discordia.voice.application.port.in;

/** Actividad de las salas de LiveKit, informada por su webhook. */
public interface VoiceRoomActivityUseCase {

  /**
   * Alguien entró o salió de la sala, o la sala se cerró. Si es la de un canal de voz, se avisa a
   * quienes miran ese servidor para que vuelvan a consultar los participantes.
   */
  void participantsChanged(String roomName);
}
