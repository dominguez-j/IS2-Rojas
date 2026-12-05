package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.UploadControlEntity;
import com.discordia.bis.application.model.valueObject.UploadControl;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/** Lee el control de una carga sin bloquearla ni levantar una cancelación persistida. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface UploadControlMapper {
  /**
   * @param entity control cargado, con origen posiblemente desconocido
   * @return copia de sus campos, o null para entrada null; no autoriza efectos externos
   */
  UploadControl fromEntity(UploadControlEntity entity);
}
