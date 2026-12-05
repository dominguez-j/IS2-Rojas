package com.discordia.server.application.port.out;

public interface InvitationTokenHasher {
  String hash(String token);
}
