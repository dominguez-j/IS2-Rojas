package com.discordia.user.adapter.out.persistence.devicepin;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DevicePinRepository extends JpaRepository<DevicePinEntity, UUID> {

  Optional<DevicePinEntity> findByUsernameAndDeviceId(String username, String deviceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<DevicePinEntity> findByDeviceSecretHash(String deviceSecretHash);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from DevicePinEntity p where p.username = :username")
  void deleteAllByUsername(@Param("username") String username);
}
