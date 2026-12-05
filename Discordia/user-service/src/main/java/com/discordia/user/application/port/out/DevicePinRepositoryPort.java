package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

public interface DevicePinRepositoryPort {
  Optional<DevicePin> findByUsernameAndDeviceId(Username username, String deviceId);

  /** Bloquea la fila para que intentos concurrentes no se salteen el contador de fallos. */
  Optional<DevicePin> findByDeviceSecretHashForUpdate(String deviceSecretHash);

  DevicePin save(DevicePin devicePin);

  /** Revoca el acceso por PIN de todos los dispositivos de la cuenta. */
  void deleteAllByUsername(Username username);
}
