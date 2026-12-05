package com.discordia.voice.adapter.in.web.controller;

import com.discordia.voice.application.port.in.VoiceRoomActivityUseCase;
import io.livekit.server.WebhookReceiver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Set;
import livekit.LivekitModels.TrackSource;
import livekit.LivekitWebhook.WebhookEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Webhook del proyecto de LiveKit (una sola URL, configurada en LiveKit Cloud). No lleva JWT de
 * usuario: la autenticidad se comprueba con la firma que LiveKit pone en {@code Authorization},
 * hecha con la misma API key y secret del proyecto.
 */
@RestController
@Tag(name = "Webhook de LiveKit", description = "Eventos de las salas de LiveKit")
public class LiveKitWebhookController {

  public static final String PATH = "/api/v1/voice/livekit/webhook";

  /** Eventos que cambian quién está en una sala. El mute no genera webhook. */
  static final Set<String> PARTICIPANT_EVENTS =
      Set.of(
          "participant_joined",
          "participant_left",
          "participant_connection_aborted",
          "room_finished");

  /**
   * Prender la cámara o compartir pantalla publica una pista; el micrófono no se cuenta porque se
   * publica al entrar y duplicaría el aviso de {@code participant_joined}.
   */
  static final Set<String> TRACK_EVENTS = Set.of("track_published", "track_unpublished");

  private static final Set<TrackSource> VISIBLE_SOURCES =
      Set.of(TrackSource.CAMERA, TrackSource.SCREEN_SHARE);

  private static final Logger LOG = LoggerFactory.getLogger(LiveKitWebhookController.class);

  private final WebhookReceiver receiver;
  private final VoiceRoomActivityUseCase roomActivity;

  public LiveKitWebhookController(WebhookReceiver receiver, VoiceRoomActivityUseCase roomActivity) {
    this.receiver = receiver;
    this.roomActivity = roomActivity;
  }

  @PostMapping(PATH)
  @Operation(summary = "Recibir un evento de sala de LiveKit")
  @ApiResponse(responseCode = "200", description = "Evento recibido")
  @ApiResponse(responseCode = "401", description = "Firma ausente o inválida")
  public ResponseEntity<Void> receive(
      @RequestBody String body,
      @RequestHeader(name = "Authorization", required = false) String authorization) {
    WebhookEvent event;
    try {
      event = receiver.receive(body, authorization);
    } catch (Exception invalid) {
      // Firma inválida, cuerpo alterado o JSON ilegible (el SDK puede lanzar excepciones checked).
      LOG.warn("Rejected LiveKit webhook: {}", invalid.getClass().getSimpleName());
      return ResponseEntity.status(401).build();
    }
    if (PARTICIPANT_EVENTS.contains(event.getEvent()) || changesWhatOthersSee(event)) {
      roomActivity.participantsChanged(event.getRoom().getName());
    }
    return ResponseEntity.ok().build();
  }

  private static boolean changesWhatOthersSee(WebhookEvent event) {
    return TRACK_EVENTS.contains(event.getEvent())
        && VISIBLE_SOURCES.contains(event.getTrack().getSource());
  }
}
