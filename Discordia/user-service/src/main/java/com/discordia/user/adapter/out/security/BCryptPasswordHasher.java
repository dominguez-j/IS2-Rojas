package com.discordia.user.adapter.out.security;

import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.domain.exception.InvalidPasswordException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BCryptPasswordHasher implements PasswordHasher {

  private static final int MAX_BYTES = 72;

  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

  @Override
  public String hash(String rawPassword) {
    if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw new InvalidPasswordException("password cannot be more than " + MAX_BYTES + " bytes");
    }
    return encoder.encode(rawPassword);
  }

  @Override
  public boolean matches(String rawPassword, String hashedPassword) {
    if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      return false;
    }
    return encoder.matches(rawPassword, hashedPassword);
  }
}
