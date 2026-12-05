package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AvatarUploadRepositoryPort {
  /** Serializes changes for this owner until commit; returns whether the owner is active. */
  boolean lockOwner(Username owner);

  /** Allocates the next request position while the caller holds the owner lock. */
  long nextRequestSequence(Username owner);

  void save(AvatarUpload upload);

  Optional<AvatarUpload> findById(UUID uploadId);

  /** Reads only the owner identity so the attempt can be loaded after acquiring its lock. */
  Optional<Username> findOwner(UUID uploadId);

  /** Returns the sole VALID attempt, not the newest pending request. */
  Optional<AvatarUpload> findCurrent(Username owner);

  List<AvatarUpload> findUnconfirmed(Username owner);

  List<UUID> findUnconfirmedDue(Instant now, int limit);
}
