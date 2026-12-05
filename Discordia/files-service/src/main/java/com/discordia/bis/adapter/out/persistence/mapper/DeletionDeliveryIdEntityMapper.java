package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.DeletionDeliveryIdEntity;
import com.discordia.bis.application.model.valueObject.DeletionDeliveryId;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/** Traduce la identidad compuesta de un recibo, sin generar ni sustituir sus valores. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DeletionDeliveryIdEntityMapper {
  /**
   * @param id par deletion_id/request_no válido
   * @return clave JPA equivalente, o null para entrada null
   */
  DeletionDeliveryIdEntity toEntity(DeletionDeliveryId id);

  /**
   * @param entity clave JPA cargada y válida
   * @return identidad de aplicación equivalente, o null para entrada null
   */
  DeletionDeliveryId fromEntity(DeletionDeliveryIdEntity entity);
}
