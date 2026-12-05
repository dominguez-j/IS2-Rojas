package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.domain.model.EmojiFileDeletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EmojiFileDeletionRepositoryAdapter implements EmojiFileDeletionRepositoryPort {

  private final EmojiFileDeletionRepository repository;
  private final EmojiFileDeletionMapper mapper;

  public EmojiFileDeletionRepositoryAdapter(
      EmojiFileDeletionRepository repository, EmojiFileDeletionMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public EmojiFileDeletion save(EmojiFileDeletion deletion) {
    return mapper.toDomain(repository.save(mapper.toEntity(deletion)));
  }

  @Override
  public boolean existsByEmojiId(UUID emojiId) {
    return repository.existsByEmojiId(emojiId);
  }

  @Override
  public Optional<EmojiFileDeletion> findByIdForUpdate(UUID deletionId) {
    return repository.findByIdForUpdate(deletionId).map(mapper::toDomain);
  }

  @Override
  public List<EmojiFileDeletion> findUnconfirmedRequestedBefore(Instant limit, int batchSize) {
    return repository.findUnconfirmedRequestedBefore(limit, batchSize).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
