package com.discordia.server.application.event;

/** Signals that a committed permission obligation may be ready for dispatch. */
public enum PushPermissionsPending {
  INSTANCE,
  SYNC_REQUESTED
}
