package com.discordia.user.adapter.out.persistence.mapper.avatar;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarCropException;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class AvatarUploadMapperTest {
  @Test
  void roundTripsEveryStateAndStorageGeneration() {
    var mapper = Mappers.getMapper(AvatarUploadMapper.class);
    var attempt = upload(1).withCrop(new AvatarCrop(1920, 1080, 5000, 5000, 8000));
    var valid = attempt.applyImageValidationResult(approved(attempt), true);
    for (var state :
        java.util.List.of(
            attempt,
            valid,
            valid.supersede(),
            attempt.applyImageValidationResult(rejected(attempt), false),
            attempt.expireIfUnconfirmed(attempt.confirmationDeadline()))) {
      assertThat(mapper.toDomain(mapper.toEntity(state))).isEqualTo(state);
    }
  }

  @Test
  void preservesLegacyAbsenceAndRejectsIncompleteStoredCrop() {
    var mapper = Mappers.getMapper(AvatarUploadMapper.class);
    var entity = mapper.toEntity(upload(1));
    assertThat(mapper.toDomain(entity).crop()).isNull();
    entity.setCropWidth(100);
    assertThatThrownBy(() -> mapper.toDomain(entity))
        .isInstanceOf(InvalidAvatarCropException.class);
  }
}
