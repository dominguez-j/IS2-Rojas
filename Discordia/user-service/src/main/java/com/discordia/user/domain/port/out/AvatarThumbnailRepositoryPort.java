package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AvatarThumbnailRepositoryPort {
  Optional<AvatarThumbnail> findById(UUID uploadId);

  void save(AvatarThumbnail thumbnail);

  /** Devuelve las cargas con miniatura registrada que pertenecen al propietario. */
  List<UUID> findUploadIdsByOwner(Username owner);
}
