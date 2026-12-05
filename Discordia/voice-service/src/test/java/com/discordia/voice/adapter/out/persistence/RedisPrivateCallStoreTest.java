package com.discordia.voice.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import tools.jackson.databind.json.JsonMapper;

class RedisPrivateCallStoreTest {

  private static final UUID CALL = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
  private static final UUID DM = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
  private static final Instant CREATED = Instant.parse("2026-11-13T13:00:00Z");
  private static final String CALL_KEY = "voice:call:" + CALL;
  private static final String ALICE_KEY = "voice:call:user:alice";
  private static final String BOB_KEY = "voice:call:user:bob";

  @SuppressWarnings("unchecked")
  private final ValueOperations<String, String> values = mock(ValueOperations.class);

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final RedisPrivateCallStore store =
      new RedisPrivateCallStore(redis, JsonMapper.builder().build());

  RedisPrivateCallStoreTest() {
    when(redis.opsForValue()).thenReturn(values);
  }

  @Test
  void createsAtomicallyAndIndexesBothParticipants() {
    when(redis.execute(eq(RedisPrivateCallStore.CREATE), anyList(), any(Object[].class)))
        .thenReturn(1L);
    assertThat(store.create(openCall())).isTrue();

    ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
    verify(redis)
        .execute(
            eq(RedisPrivateCallStore.CREATE),
            eq(List.of(CALL_KEY, ALICE_KEY, BOB_KEY)),
            args.capture());
    assertThat(args.getValue()[1]).isEqualTo(String.valueOf(Duration.ofHours(12).toSeconds()));
    assertThat(args.getValue()[2]).isEqualTo(CALL.toString());
    when(values.get(CALL_KEY)).thenReturn((String) args.getValue()[0]);
    assertThat(store.find(CALL)).contains(openCall());
  }

  @Test
  void createReportsAConcurrentCall() {
    when(redis.execute(eq(RedisPrivateCallStore.CREATE), anyList(), any(Object[].class)))
        .thenReturn(0L);
    assertThat(store.create(openCall())).isFalse();
  }

  @Test
  void findOfAMissingCallIsEmpty() {
    assertThat(store.find(CALL)).isEmpty();
  }

  @Test
  void activeCallOfReadsTheParticipantIndex() {
    when(values.get(ALICE_KEY)).thenReturn(CALL.toString());

    assertThat(store.activeCallOf("alice")).contains(CALL);
    assertThat(store.activeCallOf("bob")).isEmpty();
  }

  @Test
  @SuppressWarnings("unchecked")
  void transitionToAnOpenCallIsACompareAndSetThatRenewsTheIndexes() {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);
    PrivateCall ringing = openCall();

    boolean changed = store.transition(ringing, ringing.withStatus(CallStatus.ACTIVE));

    ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
    verify(redis)
        .execute(
            eq(RedisPrivateCallStore.TRANSITION),
            eq(List.of(CALL_KEY, ALICE_KEY, BOB_KEY)),
            args.capture());
    assertThat(changed).isTrue();
    assertThat(args.getValue()).hasSize(5);
    assertThat((String) args.getValue()[0]).contains("\"RINGING\"");
    assertThat((String) args.getValue()[1]).contains("\"ACTIVE\"");
    assertThat(args.getValue()[2]).isEqualTo(String.valueOf(Duration.ofHours(12).toSeconds()));
    assertThat(args.getValue()[3]).isEqualTo(CALL.toString());
    assertThat(args.getValue()[4]).isEqualTo("open");
  }

  @Test
  @SuppressWarnings("unchecked")
  void transitionToATerminalCallKeepsItTenMinutesAndReleasesTheIndexes() {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);

    store.transition(openCall(), openCall().withStatus(CallStatus.MISSED));

    ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
    verify(redis).execute(eq(RedisPrivateCallStore.TRANSITION), anyList(), args.capture());
    assertThat(args.getValue()[2]).isEqualTo(String.valueOf(Duration.ofMinutes(10).toSeconds()));
    assertThat(args.getValue()[4]).isEqualTo("finished");
  }

  @Test
  @SuppressWarnings("unchecked")
  void transitionReportsWhenAnotherOperationChangedTheCallFirst() {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(0L);

    assertThat(store.transition(openCall(), openCall().withStatus(CallStatus.ENDED))).isFalse();
  }

  @Test
  void theExpectedValueIsTheSameJsonThatWasSaved() {
    store.create(openCall());
    ArgumentCaptor<Object[]> saved = ArgumentCaptor.forClass(Object[].class);
    verify(redis).execute(eq(RedisPrivateCallStore.CREATE), anyList(), saved.capture());
    when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);

    store.transition(openCall(), openCall().withStatus(CallStatus.ENDED));

    ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
    verify(redis).execute(eq(RedisPrivateCallStore.TRANSITION), anyList(), args.capture());
    assertThat(args.getValue()[0]).isEqualTo(saved.getValue()[0]);
  }

  private static PrivateCall openCall() {
    return new PrivateCall(CALL, DM, "alice", "bob", CallStatus.RINGING, false, CREATED);
  }
}
