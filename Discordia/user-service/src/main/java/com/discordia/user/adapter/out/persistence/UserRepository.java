package com.discordia.user.adapter.out.persistence;

import com.discordia.user.domain.model.AccountStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<UserEntity, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from UserEntity u where u.username = :username")
  Optional<UserEntity> findLockedByUsername(@Param("username") String username);

  Optional<UserEntity> findByEmailIgnoreCase(String email);

  Optional<UserEntity> findByUsername(String username);

  List<UserEntity> findByUsernameInAndDeletedAtIsNull(List<String> usernames);

  @Query(
      """
      SELECT user FROM UserEntity user
      WHERE user.deletedAt IS NULL
        AND (:query = ''
          OR LOWER(user.username) LIKE LOWER(CONCAT('%', :query, '%'))
          OR LOWER(user.email) LIKE LOWER(CONCAT('%', :query, '%')))
        AND (:status IS NULL OR user.accountStatus = :status)
      """)
  Page<UserEntity> searchForAdministration(
      @Param("query") String query, @Param("status") AccountStatus status, Pageable pageable);
}
