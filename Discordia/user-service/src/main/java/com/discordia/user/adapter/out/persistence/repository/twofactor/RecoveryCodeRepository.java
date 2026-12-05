package com.discordia.user.adapter.out.persistence.repository.twofactor;

import com.discordia.user.adapter.out.persistence.entity.twofactor.RecoveryCodeEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecoveryCodeRepository extends JpaRepository<RecoveryCodeEntity, UUID> {

  List<RecoveryCodeEntity> findByUsernameAndUsedAtIsNull(String username);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from RecoveryCodeEntity c where c.username = :username")
  void deleteAllByUsername(@Param("username") String username);
}
