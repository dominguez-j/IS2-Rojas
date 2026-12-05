package com.discordia.gateway.identity;

import java.net.URI;

/** Derives a Cloud Run ID token audience from the configured HTTPS service origin. */
public final class CloudRunAudience {
  private CloudRunAudience() {}

  public static String fromServiceOrigin(URI target) {
    if (!"https".equals(target.getScheme())
        || target.getHost() == null
        || target.getRawUserInfo() != null
        || target.getRawQuery() != null
        || target.getRawFragment() != null
        || !("".equals(target.getRawPath()) || "/".equals(target.getRawPath()))) {
      throw new IllegalArgumentException("Cloud Run IAM requires an HTTPS service origin");
    }
    return "https://" + target.getRawAuthority();
  }
}
