package com.discordia.user.adapter.out.persistence.recovery;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordRecoveryRepository extends JpaRepository<PasswordRecoveryEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<PasswordRecoveryEntity> findByTokenHash(String tokenHash);

  long countByUsernameAndCreatedAtGreaterThanEqual(String username, Instant createdAt);

  @Modifying
  @Query(
      "update PasswordRecoveryEntity recovery set recovery.usedAt = :usedAt "
          + "where recovery.username = :username and recovery.usedAt is null")
  void invalidateActiveForUser(@Param("username") String username, @Param("usedAt") Instant usedAt);
}
