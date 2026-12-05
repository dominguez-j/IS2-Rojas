package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.OutboxEntity;
import com.discordia.bis.application.model.valueObject.OutboxEntry;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/** Convierte eventos durables sin generar identidad, cambiar estado ni publicar al broker. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OutboxEntityMapper {
  /**
   * @param entry evento completo con identidad y destino ya definidos
   * @return representación JPA sin persistir, o null si la entrada es null
   */
  OutboxEntity toEntity(OutboxEntry entry);

  /**
   * @param entity evento cargado
   * @return copia de aplicación preservando identidad y estado, o null para entrada null
   */
  OutboxEntry fromEntity(OutboxEntity entity);
}
