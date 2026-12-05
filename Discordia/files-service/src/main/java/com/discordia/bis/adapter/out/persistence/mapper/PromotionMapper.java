package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.PromotionEntity;
import com.discordia.bis.application.model.valueObject.Promotion;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Traduce una promoción y su control asociado; no comprueba si la copia existe en GCS. */
@Mapper(
    componentModel = "spring",
    uses = UploadControlMapper.class,
    unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface PromotionMapper {
  /**
   * @param promotion representación completa, con IDs de relaciones ya definidos
   * @return entidad sin persistir; no propaga cambios al control asociado
   */
  @Mapping(target = "upload", ignore = true)
  PromotionEntity toEntity(Promotion promotion);

  /**
   * @param entity promoción con la relación upload accesible en la sesión activa
   * @return copia de aplicación con su control asociado, o null para entrada null
   */
  @Mapping(target = "uploadControl", source = "upload")
  Promotion fromEntity(PromotionEntity entity);
}
