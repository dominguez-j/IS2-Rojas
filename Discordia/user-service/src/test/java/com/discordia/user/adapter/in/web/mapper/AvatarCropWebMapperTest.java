package com.discordia.user.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.adapter.in.web.dto.*;
import com.discordia.user.domain.exception.InvalidAvatarCropException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

class AvatarCropWebMapperTest {
  private final AvatarCropWebMapper mapper = Mappers.getMapper(AvatarCropWebMapper.class);

  @Test
  void mapsAllFieldsAndNullsWithoutLosingInvariants() {
    var input = new AvatarCropRequest(1920, 1080, 5000, 5000, 8000);
    var crop = mapper.toDomain(input);
    assertThat(mapper.toResponse(crop))
        .isEqualTo(new AvatarCropResponse(1920, 1080, 5000, 5000, 8000));
    var id = UUID.randomUUID();
    var change = mapper.toChange(new AvatarCropUpdateRequest(id, 1920, 1080, 5000, 5000, 8000));
    assertThat(change.uploadId()).isEqualTo(id);
    assertThat(change.crop()).isEqualTo(crop);
    assertThat(mapper.toDomain((AvatarCropRequest) null)).isNull();
    assertThat(mapper.toChange(null)).isNull();
    assertThat(mapper.toResponse(null)).isNull();
    assertThatThrownBy(() -> mapper.toDomain(new AvatarCropRequest(100, 100, 0, 5000, 10000)))
        .isInstanceOf(InvalidAvatarCropException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.5", "\"5000\"", "true", "2147483648", "{}", "[]"})
  void rejectsNonIntegerTokensAndOverflowInsteadOfCoercing(String value) {
    String json =
        "{\"width\":100,\"height\":100,\"centerX\":"
            + value
            + ",\"centerY\":5000,\"radius\":10000}";
    assertThatThrownBy(() -> JsonMapper.builder().build().readValue(json, AvatarCropRequest.class))
        .isInstanceOf(RuntimeException.class);
  }
}
