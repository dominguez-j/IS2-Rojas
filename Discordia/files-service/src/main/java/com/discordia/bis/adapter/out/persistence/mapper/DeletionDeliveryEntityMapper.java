package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.DeletionDeliveryEntity;
import com.discordia.bis.application.model.valueObject.DeletionDelivery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Traduce recibos numerados; leer la obligación asociada requiere una sesión JPA activa. */
@Mapper(
    componentModel = "spring",
    uses = {DeletionDeliveryIdEntityMapper.class, DeletionRequestEntityMapper.class},
    unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DeletionDeliveryEntityMapper {
  /**
   * @param delivery recibo con identidad compuesta y obligación coherentes
   * @return entidad sin persistir; la FK usa el ID compuesto y la relación JPA queda sin asignar
   */
  @Mapping(target = "deletion", ignore = true)
  DeletionDeliveryEntity toEntity(DeletionDelivery delivery);

  /**
   * @param entity recibo con relación deletion accesible
   * @return representación de aplicación con obligación asociada, o null para entrada null
   */
  @Mapping(target = "obligation", source = "deletion")
  DeletionDelivery fromEntity(DeletionDeliveryEntity entity);
}
