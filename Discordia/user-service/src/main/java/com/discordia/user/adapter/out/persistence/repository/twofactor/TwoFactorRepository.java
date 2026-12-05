package com.discordia.user.adapter.out.persistence.repository.twofactor;

import com.discordia.user.adapter.out.persistence.entity.twofactor.TwoFactorEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TwoFactorRepository extends JpaRepository<TwoFactorEntity, String> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from TwoFactorEntity t where t.username = :username")
  Optional<TwoFactorEntity> findForUpdate(@Param("username") String username);
}
