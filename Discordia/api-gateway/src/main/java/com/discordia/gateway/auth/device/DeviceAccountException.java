package com.discordia.gateway.auth.device;

import java.util.Locale;
import org.springframework.http.HttpStatus;

final class DeviceAccountException extends RuntimeException {

  enum Reason {
    INVALID_DEVICE_TRANSPORT(HttpStatus.BAD_REQUEST),
    INVALID_ACCOUNT_USERNAME(HttpStatus.BAD_REQUEST),
    DEVICE_SESSION_REQUIRED(HttpStatus.UNAUTHORIZED),
    REAUTH_REQUIRED(HttpStatus.UNAUTHORIZED),
    ACCOUNT_IDENTITY_MISMATCH(HttpStatus.FORBIDDEN),
    ACCOUNT_NOT_LINKED(HttpStatus.NOT_FOUND),
    ACCOUNT_LIMIT_REACHED(HttpStatus.CONFLICT),
    ACCOUNT_REMOVING(HttpStatus.CONFLICT),
    DEVICE_AUTH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

    final HttpStatus status;

    Reason(HttpStatus status) {
      this.status = status;
    }

    DeviceAccountException failure() {
      return new DeviceAccountException(this);
    }
  }

  final Reason reason;

  private DeviceAccountException(Reason reason) {
    super(reason.name().toLowerCase(Locale.ROOT));
    this.reason = reason;
  }
}
