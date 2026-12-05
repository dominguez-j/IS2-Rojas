package com.discordia.server.adapter.out.security;

import com.discordia.server.application.port.out.InvitationTokenGenerator;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Component;

/** Genera tokens de 192 bits en Base64 URL-safe, aptos para usar dentro de un link. */
@Component
public class SecureRandomInvitationTokenGenerator implements InvitationTokenGenerator {
  private static final int TOKEN_BYTES = 24;

  private final SecureRandom random = new SecureRandom();

  @Override
  public String generate() {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
