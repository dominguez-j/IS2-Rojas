package com.discordia.voice.adapter.out.integration;

import com.discordia.voice.application.port.out.VoiceRoomPort;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.domain.model.VoiceParticipant;
import io.livekit.server.AccessToken;
import io.livekit.server.CanPublish;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanSubscribe;
import io.livekit.server.CanUpdateOwnMetadata;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import io.livekit.server.RoomServiceClient;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import livekit.LivekitModels.ParticipantInfo;
import livekit.LivekitModels.Room;
import livekit.LivekitModels.TrackInfo;
import livekit.LivekitModels.TrackType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import retrofit2.Call;
import retrofit2.Response;

/** Salas de voz sobre LiveKit Cloud (ADR-004 / ADR-006). El audio no pasa por este servicio. */
@Component
public class LiveKitVoiceRoomAdapter implements VoiceRoomPort {
  /** Atributo de LiveKit que publica el cliente; lo comparte con el front. */
  static final String DEAFENED_ATTRIBUTE = "deafened";

  private final String url;
  private final String apiKey;
  private final String apiSecret;
  private final RoomServiceClient roomService;

  public LiveKitVoiceRoomAdapter(
      @Value("${livekit.url}") String url,
      @Value("${livekit.api-key}") String apiKey,
      @Value("${livekit.api-secret}") String apiSecret) {
    this.url = url;
    this.apiKey = apiKey;
    this.apiSecret = apiSecret;
    // Los clientes se conectan por WebSocket (wss://); la API de salas es HTTP sobre el mismo host.
    this.roomService =
        RoomServiceClient.createClient(url.replaceFirst("^ws", "http"), apiKey, apiSecret);
  }

  @Override
  public VoiceAccess grantAccess(String roomName, String username) {
    AccessToken token = new AccessToken(apiKey, apiSecret);
    token.setIdentity(username);
    token.setName(username);
    token.addGrants(
        new RoomJoin(true),
        new RoomName(roomName),
        new CanPublish(true),
        new CanSubscribe(true),
        new CanPublishData(false),
        // Solo para sus atributos: el cliente publica ahí si está ensordecido.
        new CanUpdateOwnMetadata(true));
    return new VoiceAccess(url, token.toJwt());
  }

  @Override
  public Map<String, List<VoiceParticipant>> participants(List<String> roomNames) {
    if (roomNames.isEmpty()) {
      return Map.of();
    }

    Map<String, List<VoiceParticipant>> byRoom = new LinkedHashMap<>();
    for (Room room : execute(roomService.listRooms(roomNames))) {
      byRoom.put(
          room.getName(),
          execute(roomService.listParticipants(room.getName())).stream()
              .map(LiveKitVoiceRoomAdapter::toParticipant)
              .toList());
    }
    return byRoom;
  }

  /**
   * Lee las pistas publicadas y activas por su origen. El audio de una pantalla compartida también
   * es una pista de audio: contarlo como micrófono mostraba sin silenciar a quien compartía una
   * pestaña con sonido. Una pista sin origen (clientes viejos) se toma por su tipo.
   *
   * <p>Ensordecerse no cambia ninguna pista: el cliente lo publica como atributo del participante.
   */
  static VoiceParticipant toParticipant(ParticipantInfo info) {
    boolean microphone = false;
    boolean camera = false;
    boolean screen = false;
    for (TrackInfo track : info.getTracksList()) {
      if (track.getMuted()) continue;
      switch (track.getSource()) {
        case MICROPHONE -> microphone = true;
        case CAMERA -> camera = true;
        case SCREEN_SHARE -> screen = true;
        case UNKNOWN -> microphone |= track.getType() == TrackType.AUDIO;
        default -> {}
      }
    }
    boolean deafened = "true".equals(info.getAttributesMap().get(DEAFENED_ATTRIBUTE));
    return new VoiceParticipant(info.getIdentity(), !microphone, deafened, camera, screen);
  }

  private static <T> List<T> execute(Call<List<T>> call) {
    try {
      Response<List<T>> response = call.execute();
      if (!response.isSuccessful() || response.body() == null) {
        throw new UpstreamUnavailableException("LiveKit responded " + response.code(), null);
      }
      return response.body();
    } catch (IOException error) {
      throw new UpstreamUnavailableException("LiveKit unreachable", error);
    }
  }
}
