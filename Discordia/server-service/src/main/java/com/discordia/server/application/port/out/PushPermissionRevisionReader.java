package com.discordia.server.application.port.out;

import java.util.UUID;

/** Reads the version of the permissions exposed by Server Service. */
public interface PushPermissionRevisionReader {
  long generation();

  long readersRevision(UUID serverId);

  long membershipsRevision(String username);
}
