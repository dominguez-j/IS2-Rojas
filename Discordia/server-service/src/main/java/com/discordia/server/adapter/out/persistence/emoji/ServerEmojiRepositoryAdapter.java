package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
public class ServerEmojiRepositoryAdapter implements ServerEmojiRepositoryPort {

  private static final Set<EmojiStatus> SLOT_STATUSES =
      Set.of(EmojiStatus.PENDING, EmojiStatus.AVAILABLE);

  private final ServerEmojiRepository repository;
  private final ServerEmojiMapper mapper;

  public ServerEmojiRepositoryAdapter(ServerEmojiRepository repository, ServerEmojiMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ServerEmoji save(ServerEmoji emoji) {
    return mapper.toDomain(repository.save(mapper.toEntity(emoji)));
  }

  @Override
  public Optional<ServerEmoji> findByIdForUpdate(UUID emojiId) {
    return repository.findByIdForUpdate(emojiId).map(mapper::toDomain);
  }

  @Override
  public Optional<ServerEmoji> findAvailableByIdAndServerId(UUID emojiId, UUID serverId) {
    return repository
        .findByEmojiIdAndServerIdAndStatusAndDeletedAtIsNull(
            emojiId, serverId, EmojiStatus.AVAILABLE)
        .map(mapper::toDomain);
  }

  @Override
  public List<ServerEmoji> findAllByServerId(UUID serverId) {
    return repository.findByServerIdOrderByCreatedAtAsc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public long countSlotsInUseByServerId(UUID serverId) {
    return repository.countByServerIdAndStatusInAndDeletedAtIsNull(serverId, SLOT_STATUSES);
  }

  @Override
  public boolean existsSlotByServerIdAndNameIgnoreCase(UUID serverId, String name) {
    return repository.existsByServerIdAndNameIgnoreCaseAndStatusInAndDeletedAtIsNull(
        serverId, name, SLOT_STATUSES);
  }

  @Override
  public List<ServerEmoji> findPendingExpiringBefore(Instant limit, int batchSize) {
    return repository
        .findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
            EmojiStatus.PENDING, limit, PageRequest.of(0, batchSize))
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
