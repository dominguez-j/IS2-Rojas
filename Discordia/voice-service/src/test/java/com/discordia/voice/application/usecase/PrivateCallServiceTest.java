package com.discordia.voice.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.voice.domain.exception.CallBlockedException;
import com.discordia.voice.domain.exception.CallConflictException;
import com.discordia.voice.domain.exception.CallNotFoundException;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.model.CallAccess;
import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PrivateCallServiceTest {

  private static final UUID DM = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final UUID OTHER_DM = UUID.fromString("00000000-0000-0000-0000-00000000000b");
  private static final UUID THIRD_DM = UUID.fromString("00000000-0000-0000-0000-00000000000c");
  private static final UUID UNKNOWN_DM = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
  private static final Instant NOW = Instant.parse("2026-11-13T13:00:00Z");

  private final MutableClock clock = new MutableClock(NOW);
  private final FakePrivateCallStore store = new FakePrivateCallStore();
  private final FakeVoiceRooms rooms = new FakeVoiceRooms(Map.of());
  private final FakeConversations conversations =
      new FakeConversations(
          Map.of(
              DM, List.of("alice", "bob"),
              OTHER_DM, List.of("carol", "bob"),
              THIRD_DM, List.of("alice", "dan")));
  private final FakeCallEvents events = new FakeCallEvents();
  private final FakeContactPolicy contactPolicy = new FakeContactPolicy();
  private final PrivateCallService service =
      new PrivateCallService(conversations, store, rooms, events, contactPolicy, clock);

  @Test
  void startCreatesARingingCallAndGrantsAccessToTheDmRoom() {
    CallAccess started = start(DM, "alice");

    assertThat(started.call().status()).isEqualTo(CallStatus.RINGING);
    assertThat(started.call().caller()).isEqualTo("alice");
    assertThat(started.call().callee()).isEqualTo("bob");
    assertThat(started.call().conversationId()).isEqualTo(DM);
    assertThat(started.call().createdAt()).isEqualTo(NOW);
    assertThat(started.access().url()).isEqualTo(FakeVoiceRooms.URL);
    assertThat(started.access().token()).isEqualTo("token:dm:" + DM + ":alice");
  }

  @Test
  void startRejectsABlockedContactInEitherDirection() {
    contactPolicy.blocked = true;

    assertThatThrownBy(() -> start(DM, "alice"))
        .isInstanceOf(CallBlockedException.class)
        .hasMessage("blocked");
    assertThat(service.current("alice")).isEmpty();
    assertThat(events.statuses()).isEmpty();
  }

  @Test
  void startRejectsAConversationWhosePeerNoLongerExists() {
    contactPolicy.recipientExists = false;

    assertThatThrownBy(() -> start(DM, "alice")).isInstanceOf(ConversationNotFoundException.class);
  }

  @Test
  void startAgainInTheSameConversationReturnsTheSameCall() {
    PrivateCall first = start(DM, "alice").call();

    CallAccess again = start(DM, "alice");

    assertThat(again.call().callId()).isEqualTo(first.callId());
    assertThat(again.access().token()).isEqualTo("token:dm:" + DM + ":alice");
    assertThat(events.ringing())
        .containsExactly(new FakeCallEvents.Ringing(first, NOW.plusSeconds(30)));
  }

  @Test
  void competingStartReturnsTheSavedCallWithoutAnotherEvent() {
    var racingStore =
        new FakePrivateCallStore() {
          @Override
          public boolean create(PrivateCall candidate) {
            service.start(DM, false, "alice", "token-alice");
            return false;
          }

          @Override
          public java.util.Optional<UUID> activeCallOf(String username) {
            return store.activeCallOf(username);
          }

          @Override
          public java.util.Optional<PrivateCall> find(UUID id) {
            return store.find(id);
          }
        };
    var contender =
        new PrivateCallService(conversations, racingStore, rooms, events, contactPolicy, clock);
    var call = contender.start(DM, false, "alice", "token-alice").call();
    assertThat(store.find(call.callId())).contains(call);
    assertThat(events.statuses()).containsExactly(CallStatus.RINGING);
    assertThat(events.ringing())
        .containsExactly(new FakeCallEvents.Ringing(call, NOW.plusSeconds(30)));
  }

  @Test
  void callerCanRejoinAnAcceptedCall() {
    PrivateCall call = start(DM, "alice").call();
    service.accept(call.callId(), "bob");

    CallAccess rejoined = start(DM, "alice");

    assertThat(rejoined.call().callId()).isEqualTo(call.callId());
    assertThat(rejoined.call().status()).isEqualTo(CallStatus.ACTIVE);
  }

  @Test
  void calleeCannotEnterARingingCallThroughStart() {
    start(DM, "alice");

    assertThatThrownBy(() -> start(DM, "bob")).isInstanceOf(CallConflictException.class);
  }

  @Test
  void startWhileTheCallerIsBusyInAnotherConversationIsConflict() {
    start(DM, "alice");

    assertThatThrownBy(() -> start(THIRD_DM, "alice")).isInstanceOf(CallConflictException.class);
  }

  @Test
  void startWhileTheCalleeIsBusyInAnotherConversationIsConflict() {
    start(DM, "alice");

    // carol llama a bob, que ya está sonando con alice.
    assertThatThrownBy(() -> start(OTHER_DM, "carol")).isInstanceOf(CallConflictException.class);
  }

  @Test
  void incomingCallIsVisibleOnlyToTheCallee() {
    PrivateCall call = start(DM, "alice").call();

    assertThat(service.incoming("bob")).containsExactly(call);
    assertThat(service.incoming("alice")).isEmpty();
  }

  @Test
  void calleeAcceptingActivatesTheCallAndGrantsAccessToTheSameRoom() {
    PrivateCall call = start(DM, "alice").call();

    CallAccess accepted = service.accept(call.callId(), "bob");

    assertThat(accepted.call().status()).isEqualTo(CallStatus.ACTIVE);
    assertThat(accepted.access().token()).isEqualTo("token:dm:" + DM + ":bob");
    assertThat(service.get(call.callId(), "alice").status()).isEqualTo(CallStatus.ACTIVE);
    assertThat(service.incoming("bob")).isEmpty();
  }

  @Test
  void callerCannotAccept() {
    PrivateCall call = start(DM, "alice").call();

    assertThatThrownBy(() -> service.accept(call.callId(), "alice"))
        .isInstanceOf(CallConflictException.class);
  }

  @Test
  void rejectingMarksTheCallRejectedAndFreesTheCallee() {
    PrivateCall call = start(DM, "alice").call();

    PrivateCall rejected = service.reject(call.callId(), "bob");

    assertThat(rejected.status()).isEqualTo(CallStatus.REJECTED);
    assertThat(service.get(call.callId(), "alice").status()).isEqualTo(CallStatus.REJECTED);
    assertThat(service.current("bob")).isEmpty();
    assertThat(service.current("alice")).isEmpty();
  }

  @Test
  void callerCannotReject() {
    PrivateCall call = start(DM, "alice").call();

    assertThatThrownBy(() -> service.reject(call.callId(), "alice"))
        .isInstanceOf(CallConflictException.class);
  }

  @Test
  void rejectingAnAcceptedCallIsConflict() {
    PrivateCall call = start(DM, "alice").call();
    service.accept(call.callId(), "bob");

    assertThatThrownBy(() -> service.reject(call.callId(), "bob"))
        .isInstanceOf(CallConflictException.class);
  }

  @Test
  void ringTimeoutMarksTheCallMissedWhenItIsRead() {
    PrivateCall call = start(DM, "alice").call();

    clock.advance(Duration.ofSeconds(29));
    assertThat(service.get(call.callId(), "bob").status()).isEqualTo(CallStatus.RINGING);

    clock.advance(Duration.ofSeconds(1));
    assertThat(service.get(call.callId(), "bob").status()).isEqualTo(CallStatus.MISSED);
    assertThat(service.incoming("bob")).isEmpty();
    assertThat(service.current("alice")).isEmpty();
  }

  @Test
  void acceptingAfterTheRingTimeoutIsConflict() {
    PrivateCall call = start(DM, "alice").call();
    clock.advance(Duration.ofSeconds(30));

    assertThatThrownBy(() -> service.accept(call.callId(), "bob"))
        .isInstanceOf(CallConflictException.class);
    assertThat(service.get(call.callId(), "alice").status()).isEqualTo(CallStatus.MISSED);
  }

  @Test
  void expiredRingingCallDoesNotBlockANewCall() {
    PrivateCall first = start(DM, "alice").call();
    clock.advance(Duration.ofSeconds(30));

    PrivateCall next = start(DM, "alice").call();

    assertThat(next.callId()).isNotEqualTo(first.callId());
    assertThat(next.status()).isEqualTo(CallStatus.RINGING);
    assertThat(service.get(first.callId(), "bob").status()).isEqualTo(CallStatus.MISSED);
  }

  @Test
  void eitherParticipantCanEndAnActiveCallAndEndingIsIdempotent() {
    PrivateCall call = start(DM, "alice").call();
    service.accept(call.callId(), "bob");

    PrivateCall ended = service.end(call.callId(), "alice");
    PrivateCall endedAgain = service.end(call.callId(), "bob");

    assertThat(ended.status()).isEqualTo(CallStatus.ENDED);
    assertThat(endedAgain).isEqualTo(ended);
    assertThat(service.current("bob")).isEmpty();
  }

  @Test
  void callerCanCancelARingingCall() {
    PrivateCall call = start(DM, "alice").call();

    assertThat(service.end(call.callId(), "alice").status()).isEqualTo(CallStatus.ENDED);
    assertThat(service.incoming("bob")).isEmpty();
  }

  @Test
  void endingAfterTheRingTimeoutKeepsMissed() {
    PrivateCall call = start(DM, "alice").call();
    clock.advance(Duration.ofSeconds(30));

    assertThat(service.end(call.callId(), "alice").status()).isEqualTo(CallStatus.MISSED);
  }

  @Test
  void strangersCannotSeeOrChangeACall() {
    PrivateCall call = start(DM, "alice").call();

    assertThatThrownBy(() -> service.get(call.callId(), "carol"))
        .isInstanceOf(CallNotFoundException.class);
    assertThatThrownBy(() -> service.accept(call.callId(), "carol"))
        .isInstanceOf(CallNotFoundException.class);
    assertThatThrownBy(() -> service.end(call.callId(), "carol"))
        .isInstanceOf(CallNotFoundException.class);
  }

  @Test
  void unknownCallIsNotFound() {
    assertThatThrownBy(() -> service.get(UUID.randomUUID(), "alice"))
        .isInstanceOf(CallNotFoundException.class);
  }

  @Test
  void currentIsEmptyWithoutCalls() {
    assertThat(service.current("alice")).isEmpty();
    assertThat(service.incoming("alice")).isEmpty();
  }

  @Test
  void unknownConversationIsNotFound() {
    assertThatThrownBy(() -> start(UNKNOWN_DM, "alice"))
        .isInstanceOf(ConversationNotFoundException.class);
    assertThat(service.current("alice")).isEmpty();
  }

  @Test
  void everyStateChangeIsPublishedOnce() {
    PrivateCall call = start(DM, "alice").call();
    service.accept(call.callId(), "bob");
    service.end(call.callId(), "bob");
    service.end(call.callId(), "alice");

    assertThat(events.statuses())
        .containsExactly(CallStatus.RINGING, CallStatus.ACTIVE, CallStatus.ENDED);
    assertThat(events.ringing())
        .containsExactly(new FakeCallEvents.Ringing(call, NOW.plusSeconds(30)));
  }

  @Test
  void rejectingAndMissingArePublished() {
    PrivateCall rejected = start(DM, "alice").call();
    service.reject(rejected.callId(), "bob");
    PrivateCall missed = start(DM, "alice").call();
    clock.advance(Duration.ofSeconds(30));
    service.current("alice");
    service.current("bob");

    assertThat(events.statuses())
        .containsExactly(
            CallStatus.RINGING, CallStatus.REJECTED, CallStatus.RINGING, CallStatus.MISSED);
    assertThat(service.get(missed.callId(), "bob").status()).isEqualTo(CallStatus.MISSED);
    assertThat(events.ringing())
        .extracting(FakeCallEvents.Ringing::call)
        .containsExactly(rejected, missed);
  }

  @Test
  void readsWithoutChangesPublishNothing() {
    PrivateCall call = start(DM, "alice").call();

    service.current("alice");
    service.incoming("bob");
    service.get(call.callId(), "bob");
    start(DM, "alice");

    assertThat(events.statuses()).containsExactly(CallStatus.RINGING);
  }

  @Test
  void acceptLosingAgainstAConcurrentEndIsConflictAndDoesNotReviveTheCall() {
    PrivateCall call = start(DM, "alice").call();
    var racing =
        new FakePrivateCallStore() {
          @Override
          public boolean transition(PrivateCall current, PrivateCall next) {
            // Entre la lectura de accept y su escritura, alice cortó desde otra instancia.
            store.transition(current, current.withStatus(CallStatus.ENDED));
            return store.transition(current, next);
          }

          @Override
          public java.util.Optional<PrivateCall> find(UUID callId) {
            return store.find(callId);
          }
        };
    var racingService =
        new PrivateCallService(conversations, racing, rooms, events, contactPolicy, clock);

    assertThatThrownBy(() -> racingService.accept(call.callId(), "bob"))
        .isInstanceOf(CallConflictException.class);
    assertThat(service.get(call.callId(), "alice").status()).isEqualTo(CallStatus.ENDED);
    assertThat(service.current("bob")).isEmpty();
  }

  @Test
  void endRetriesWhenTheCallWasAcceptedConcurrently() {
    PrivateCall call = start(DM, "alice").call();
    var racing =
        new FakePrivateCallStore() {
          private boolean raced;

          @Override
          public boolean transition(PrivateCall current, PrivateCall next) {
            if (!raced) {
              // El primer intento de end pierde: bob contestó justo antes.
              raced = true;
              store.transition(current, current.withStatus(CallStatus.ACTIVE));
              return false;
            }
            return store.transition(current, next);
          }

          @Override
          public java.util.Optional<PrivateCall> find(UUID callId) {
            return store.find(callId);
          }
        };
    var racingService =
        new PrivateCallService(conversations, racing, rooms, events, contactPolicy, clock);

    PrivateCall ended = racingService.end(call.callId(), "alice");

    assertThat(ended.status()).isEqualTo(CallStatus.ENDED);
    assertThat(service.current("bob")).isEmpty();
  }

  private CallAccess start(UUID conversationId, String username) {
    return service.start(conversationId, false, username, "token-" + username);
  }

  /** Reloj controlable: avanzar el tiempo es lo que dispara el vencimiento del timbre. */
  static final class MutableClock extends Clock {

    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
