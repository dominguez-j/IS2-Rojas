package com.discordia.server.adapter.out.persistence.emoji;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ServerEmojiRepositoryAdapterTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final Instant NOW = Instant.parse("2026-11-03T12:00:00Z");

  @Mock private ServerEmojiRepository repository;

  @Spy private ServerEmojiMapper mapper = Mappers.getMapper(ServerEmojiMapper.class);

  @InjectMocks private ServerEmojiRepositoryAdapter adapter;

  @Test
  void mapsEveryFieldBothWays() {
    ServerEmoji emoji = pending().approve("emojis/x", "image/gif", 20).delete("lucia", NOW);
    when(repository.save(mapper.toEntity(emoji)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(adapter.save(emoji)).isEqualTo(emoji);
  }

  @Test
  void delegatesTheQueries() {
    ServerEmoji emoji = pending();
    ServerEmojiEntity entity = mapper.toEntity(emoji);
    when(repository.findByIdForUpdate(emoji.emojiId())).thenReturn(Optional.of(entity));
    when(repository.findByEmojiIdAndServerIdAndStatusAndDeletedAtIsNull(
            emoji.emojiId(), SERVER_ID, EmojiStatus.AVAILABLE))
        .thenReturn(Optional.empty());
    when(repository.findByServerIdOrderByCreatedAtAsc(SERVER_ID)).thenReturn(List.of(entity));
    when(repository.countByServerIdAndStatusInAndDeletedAtIsNull(eq(SERVER_ID), anyCollection()))
        .thenReturn(3L);
    when(repository.existsByServerIdAndNameIgnoreCaseAndStatusInAndDeletedAtIsNull(
            eq(SERVER_ID), eq("party"), anyCollection()))
        .thenReturn(true);
    when(repository.findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
            eq(EmojiStatus.PENDING), eq(NOW), any(Pageable.class)))
        .thenReturn(List.of(entity));

    assertThat(adapter.findByIdForUpdate(emoji.emojiId())).contains(emoji);
    assertThat(adapter.findAvailableByIdAndServerId(emoji.emojiId(), SERVER_ID)).isEmpty();
    assertThat(adapter.findAllByServerId(SERVER_ID)).containsExactly(emoji);
    assertThat(adapter.countSlotsInUseByServerId(SERVER_ID)).isEqualTo(3L);
    assertThat(adapter.existsSlotByServerIdAndNameIgnoreCase(SERVER_ID, "party")).isTrue();
    assertThat(adapter.findPendingExpiringBefore(NOW, 10)).containsExactly(emoji);
  }

  private static ServerEmoji pending() {
    return ServerEmoji.pending(
        UUID.randomUUID(),
        SERVER_ID,
        "party",
        new EmojiUpload("image/png", 10),
        "mateo",
        NOW,
        NOW.plusSeconds(600));
  }
}
