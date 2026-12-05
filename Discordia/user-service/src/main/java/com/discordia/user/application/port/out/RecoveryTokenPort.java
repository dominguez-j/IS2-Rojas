package com.discordia.user.application.port.out;

public interface RecoveryTokenPort {
  String generate();

  String hash(String token);
}
