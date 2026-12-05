package com.discordia.user.adapter.out.persistence.devicepin;

import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DevicePinRepositoryAdapter implements DevicePinRepositoryPort {
  private final DevicePinRepository repository;

  @Override
  public Optional<DevicePin> findByUsernameAndDeviceId(Username username, String deviceId) {
    return repository.findByUsernameAndDeviceId(username.value(), deviceId).map(this::toDomain);
  }

  @Override
  public Optional<DevicePin> findByDeviceSecretHashForUpdate(String deviceSecretHash) {
    return repository.findByDeviceSecretHash(deviceSecretHash).map(this::toDomain);
  }

  @Override
  public DevicePin save(DevicePin devicePin) {
    return toDomain(repository.save(toEntity(devicePin)));
  }

  @Override
  public void deleteAllByUsername(Username username) {
    repository.deleteAllByUsername(username.value());
  }

  private DevicePinEntity toEntity(DevicePin devicePin) {
    return new DevicePinEntity(
        devicePin.pinId(),
        devicePin.username().value(),
        devicePin.deviceId(),
        devicePin.pinHash(),
        devicePin.deviceSecretHash(),
        devicePin.failedAttempts(),
        devicePin.lockedUntil(),
        devicePin.createdAt(),
        devicePin.updatedAt());
  }

  private DevicePin toDomain(DevicePinEntity entity) {
    return new DevicePin(
        entity.getPinId(),
        new Username(entity.getUsername()),
        entity.getDeviceId(),
        entity.getPinHash(),
        entity.getDeviceSecretHash(),
        entity.getFailedAttempts(),
        entity.getLockedUntil(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
