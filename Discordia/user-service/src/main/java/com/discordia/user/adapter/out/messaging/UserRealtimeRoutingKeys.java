package com.discordia.user.adapter.out.messaging;

final class UserRealtimeRoutingKeys {
  private UserRealtimeRoutingKeys() {}

  static String thumbnailUpdated() {
    return "users.profile.thumbnail-updated.v1";
  }

  static String presenceStateChanged() {
    return "users.presence.state-changed.v1";
  }
}
