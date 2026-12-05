package com.discordia.server.adapter.out.persistence.emoji;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.discordia.server.domain.model.EmojiFileDeletion;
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

@ExtendWith(MockitoExtension.class)
class EmojiFileDeletionRepositoryAdapterTest {

  private static final Instant NOW = Instant.parse("2026-11-12T12:00:00Z");

  @Mock private EmojiFileDeletionRepository repository;

  @Spy private EmojiFileDeletionMapper mapper = Mappers.getMapper(EmojiFileDeletionMapper.class);

  @InjectMocks private EmojiFileDeletionRepositoryAdapter adapter;

  private final EmojiFileDeletion deletion =
      new EmojiFileDeletion(
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          "EXPIRED",
          NOW.plusSeconds(60),
          2,
          NOW,
          NOW.plusSeconds(90));

  @Test
  void mapsEveryFieldBothWays() {
    when(repository.save(mapper.toEntity(deletion)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(adapter.save(deletion)).isEqualTo(deletion);
  }

  @Test
  void delegatesTheQueries() {
    var entity = mapper.toEntity(deletion);
    when(repository.existsByEmojiId(deletion.emojiId())).thenReturn(true);
    when(repository.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(entity));
    when(repository.findUnconfirmedRequestedBefore(NOW, 10)).thenReturn(List.of(entity));

    assertThat(adapter.existsByEmojiId(deletion.emojiId())).isTrue();
    assertThat(adapter.findByIdForUpdate(deletion.deletionId())).contains(deletion);
    assertThat(adapter.findUnconfirmedRequestedBefore(NOW, 10)).containsExactly(deletion);
  }
}
