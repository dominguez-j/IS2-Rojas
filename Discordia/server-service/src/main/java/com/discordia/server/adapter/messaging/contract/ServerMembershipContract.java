package com.discordia.server.adapter.messaging.contract;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ServerMembershipContract {
  public static final String REQUEST_EXCHANGE = "request-to.server";
  public static final String RESPONSE_EXCHANGE = "server.events";
  public static final String REQUEST_ROUTING_KEY = "server.membership.user-servers.v1";
  public static final String RESPONSE_ROUTING_KEY = "server.membership.user-servers-response.v1";
  public static final String REQUEST_QUEUE = "server.membership.user-servers.v1";
  public static final String REQUEST_TYPE = "user-servers-membership-request";
  public static final String RESPONSE_TYPE = "user-servers-membership-response";
  public static final int VERSION = 1;

  private ServerMembershipContract() {}

  static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  static void username(String username) {
    require(
        username != null && username.matches("[a-z0-9._-]{3,22}"), "Invalid canonical username");
  }

  static Map<String, Object> context(Map<String, Object> context) {
    return context == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(context));
  }
}
