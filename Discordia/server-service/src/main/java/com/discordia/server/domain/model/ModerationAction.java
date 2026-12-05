package com.discordia.server.domain.model;

import java.util.Arrays;

/**
 * Acción de moderación registrada en el log de auditoría. {@link #code()} es el valor que se
 * persiste y el que viaja por la API; el nombre de la constante es solo Java.
 */
public enum ModerationAction {
  BAN("ban"),
  UNBAN("unban"),
  KICK("kick"),
  MUTE("mute"),
  UNMUTE("unmute"),
  ROLE_CREATED("role_created"),
  ROLE_UPDATED("role_updated"),
  ROLE_DELETED("role_deleted"),
  ROLE_ASSIGNED("role_assigned"),
  ROLE_REVOKED("role_revoked"),
  // Server actions
  SERVER_CREATED("server_created"),
  SERVER_UPDATED("server_updated"),
  SERVER_DELETED("server_deleted"),
  // Ownership transfer
  OWNERSHIP_TRANSFER_REQUESTED("ownership_transfer_requested"),
  OWNERSHIP_TRANSFER_ACCEPTED("ownership_transfer_accepted"),
  OWNERSHIP_TRANSFER_REJECTED("ownership_transfer_rejected"),
  // Blocked words
  BLOCKED_WORDS_UPDATED("blocked_words_updated"),
  // Channels
  CHANNEL_CREATED("channel_created"),
  CHANNEL_UPDATED("channel_updated"),
  CHANNEL_DELETED("channel_deleted"),
  CHANNEL_PERMISSIONS_OVERRIDDEN("channel_permissions_overridden"),
  // Categories
  CATEGORY_CREATED("category_created"),
  CATEGORY_UPDATED("category_updated"),
  CATEGORY_DELETED("category_deleted"),
  // Messages
  MESSAGE_DELETED("message_deleted"),
  // Reports
  REPORT_CREATED("report_created"),
  REPORT_RESOLVED("report_resolved"),
  REPORT_RESOLVED_WITH_ACTIONS("report_resolved_with_actions"),
  // Invitations
  INVITATION_GENERATED("invitation_generated"),
  INVITATION_REVOKED("invitation_revoked"),
  INVITATION_USED("invitation_used"),
  // Emojis
  EMOJI_UPLOADED("emoji_uploaded"),
  EMOJI_DELETED("emoji_deleted"),
  // Server icon
  SERVER_ICON_UPDATED("server_icon_updated"),
  SERVER_ICON_REMOVED("server_icon_removed");

  private final String code;

  ModerationAction(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }

  public static ModerationAction fromCode(String code) {
    return Arrays.stream(values())
        .filter(action -> action.code.equals(code))
        .findFirst()
        .orElseThrow(
            () -> new IllegalArgumentException("Unknown moderation action '" + code + "'"));
  }
}
