package com.discordia.user.adapter.in.web.mapper;

import com.discordia.user.adapter.in.web.dto.*;
import com.discordia.user.domain.exception.InvalidAvatarCropException;
import com.discordia.user.domain.model.valueObject.*;
import org.mapstruct.Mapper;

/** Traduce recortes HTTP a valores de dominio validados y respuestas sin infraestructura. */
@Mapper(componentModel = "spring")
public interface AvatarCropWebMapper {
  /**
   * Construye un recorte completo y comprueba sus invariantes.
   *
   * @param request recorte completo o null
   * @return valor validado o null
   * @throws InvalidAvatarCropException si falta un campo, está fuera de rango o el círculo no cabe
   */
  AvatarCrop toDomain(AvatarCropRequest request);

  /**
   * Construye la geometría de una edición sin modificar persistencia.
   *
   * @param request edición completa o null
   * @return valor validado o null
   * @throws InvalidAvatarCropException si la geometría es inválida
   */
  AvatarCrop toDomain(AvatarCropUpdateRequest request);

  /**
   * Expone los valores guardados con las mismas unidades del contrato HTTP.
   *
   * @param crop recorte guardado o null
   * @return respuesta con los mismos valores, o null
   */
  AvatarCropResponse toResponse(AvatarCrop crop);

  /**
   * Asocia la geometría validada a la carga seleccionada, sin comprobar propiedad ni vigencia.
   *
   * @param request edición completa o null
   * @return cambio para la carga indicada, o null
   * @throws InvalidAvatarCropException si falta el identificador o la geometría es inválida
   */
  default AvatarCropChange toChange(AvatarCropUpdateRequest request) {
    return request == null ? null : new AvatarCropChange(request.uploadId(), toDomain(request));
  }
}
