package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.FingerprintUnavailable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class MessageIdentityPolicy {
  private MessageIdentityPolicy() {}

  public static String fingerprint(String identity) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(identity.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new FingerprintUnavailable(impossible);
    }
  }
}
