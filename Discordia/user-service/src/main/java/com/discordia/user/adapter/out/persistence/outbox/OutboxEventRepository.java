package com.discordia.user.adapter.out.persistence.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {
  @org.springframework.data.jpa.repository.Query(
      """
      select e from OutboxEventEntity e where e.publishedAt is null
        and e.eventType not in ('AvatarObjectsDeletionRequested.v1',
          'AvatarObjectsDeletionRequested.v2', 'AvatarObjectsDeletionRequested.v3')
      order by e.createdAt, e.eventId
      """)
  List<OutboxEventEntity> findByPublishedAtIsNullOrderByCreatedAtAsc(Pageable pageable);
}
