package com.discordia.server.application.event;

/** Motivo por el que cambia la autorización cacheada de un canal. */
public enum AuthorizationChangeReason {
  ROLE_UPDATED("role_updated"),
  ROLE_DELETED("role_deleted"),
  ROLE_ASSIGNED("role_assigned"),
  ROLE_REMOVED("role_removed"),
  MEMBER_JOINED("member_joined"),
  MEMBER_LEFT("member_left"),
  MEMBER_KICKED("member_kicked"),
  MEMBER_BANNED("member_banned"),
  MEMBER_UNBANNED("member_unbanned"),
  MEMBER_MUTED("member_muted"),
  MEMBER_UNMUTED("member_unmuted"),
  CHANNEL_PERMISSIONS_OVERRIDDEN("channel_permissions_overridden"),
  BLOCKED_WORDS_UPDATED("blocked_words_updated"),
  OWNERSHIP_TRANSFERRED("ownership_transferred");

  private final String code;

  AuthorizationChangeReason(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }
}
