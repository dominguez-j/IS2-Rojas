package com.discordia.voice.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.voice.domain.model.VoiceParticipant;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.util.List;
import java.util.Map;
import livekit.LivekitModels.ParticipantInfo;
import livekit.LivekitModels.TrackInfo;
import livekit.LivekitModels.TrackSource;
import livekit.LivekitModels.TrackType;
import org.junit.jupiter.api.Test;

class LiveKitVoiceRoomAdapterTest {

  private static final String SECRET = "livekit-secret-of-at-least-32-bytes";

  private final LiveKitVoiceRoomAdapter adapter =
      new LiveKitVoiceRoomAdapter("wss://discordia.livekit.cloud", "key", SECRET);

  @Test
  void grantsAccessOnlyToThatRoom() throws Exception {
    var access = adapter.grantAccess("server:channel", "santi");

    var jwt = SignedJWT.parse(access.token());
    assertThat(jwt.verify(new MACVerifier(SECRET))).isTrue();
    assertThat(access.url()).isEqualTo("wss://discordia.livekit.cloud");
    assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo("santi");
    assertThat(jwt.getJWTClaimsSet().getIssuer()).isEqualTo("key");
    @SuppressWarnings("unchecked")
    var video = (Map<String, Object>) jwt.getJWTClaimsSet().getClaim("video");
    assertThat(video).containsEntry("roomJoin", true).containsEntry("room", "server:channel");
    // Puede actualizar solo sus atributos, para publicar si está ensordecido.
    assertThat(video).containsEntry("canUpdateOwnMetadata", true);
  }

  @Test
  void withoutRoomsDoesNotCallLiveKit() {
    assertThat(adapter.participants(List.of())).isEmpty();
  }

  @Test
  void participantWithActiveMicrophoneIsNotMuted() {
    var info = participant("ana", track(TrackType.AUDIO, TrackSource.MICROPHONE, false));

    assertThat(LiveKitVoiceRoomAdapter.toParticipant(info).muted()).isFalse();
  }

  @Test
  void participantWithMutedOrMissingMicrophoneIsMuted() {
    var muted = participant("ana", track(TrackType.AUDIO, TrackSource.MICROPHONE, true));

    assertThat(LiveKitVoiceRoomAdapter.toParticipant(muted).muted()).isTrue();
    assertThat(LiveKitVoiceRoomAdapter.toParticipant(participant("leo")).muted()).isTrue();
  }

  @Test
  void screenShareAudioDoesNotCountAsMicrophone() {
    var info =
        participant(
            "ana",
            track(TrackType.AUDIO, TrackSource.MICROPHONE, true),
            track(TrackType.VIDEO, TrackSource.SCREEN_SHARE, false),
            track(TrackType.AUDIO, TrackSource.SCREEN_SHARE_AUDIO, false));

    var participant = LiveKitVoiceRoomAdapter.toParticipant(info);

    assertThat(participant.muted()).isTrue();
    assertThat(participant.screenSharing()).isTrue();
  }

  @Test
  void reportsCameraAndScreenOnlyWhileTheyAreActive() {
    var active =
        participant(
            "ana",
            track(TrackType.VIDEO, TrackSource.CAMERA, false),
            track(TrackType.VIDEO, TrackSource.SCREEN_SHARE, false));
    var paused = participant("leo", track(TrackType.VIDEO, TrackSource.CAMERA, true));

    assertThat(LiveKitVoiceRoomAdapter.toParticipant(active))
        .extracting(VoiceParticipant::camera, VoiceParticipant::screenSharing)
        .containsExactly(true, true);
    assertThat(LiveKitVoiceRoomAdapter.toParticipant(paused))
        .extracting(VoiceParticipant::camera, VoiceParticipant::screenSharing)
        .containsExactly(false, false);
  }

  @Test
  void audioWithoutSourceCountsAsMicrophone() {
    var info = participant("ana", track(TrackType.AUDIO, TrackSource.UNKNOWN, false));

    assertThat(LiveKitVoiceRoomAdapter.toParticipant(info).muted()).isFalse();
  }

  @Test
  void readsDeafenedFromTheAttributeTheClientPublishes() {
    var deafened =
        ParticipantInfo.newBuilder().setIdentity("ana").putAttributes("deafened", "true").build();

    assertThat(LiveKitVoiceRoomAdapter.toParticipant(deafened).deafened()).isTrue();
    assertThat(LiveKitVoiceRoomAdapter.toParticipant(participant("leo")).deafened()).isFalse();
  }

  private static TrackInfo track(TrackType type, TrackSource source, boolean muted) {
    return TrackInfo.newBuilder().setType(type).setSource(source).setMuted(muted).build();
  }

  private static ParticipantInfo participant(String identity, TrackInfo... tracks) {
    return ParticipantInfo.newBuilder().setIdentity(identity).addAllTracks(List.of(tracks)).build();
  }
}
