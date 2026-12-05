package com.discordia.server.application.port.out;

import com.discordia.server.application.result.server.UserServersMembershipResult;
import java.util.UUID;

public interface UserServersMembershipResponsePublisher {
  void publish(UUID correlationId, UserServersMembershipResult result);
}
