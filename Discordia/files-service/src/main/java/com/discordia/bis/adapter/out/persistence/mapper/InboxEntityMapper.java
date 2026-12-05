package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.InboxEntity;
import com.discordia.bis.application.model.valueObject.InboxEntry;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/** Convierte recibos inbox sin persistir, deduplicar ni confirmar mensajes al broker. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface InboxEntityMapper {
  /**
   * @param entry recibo completo no nulo
   * @return representación JPA nueva, aún no guardada; null si la entrada es null
   */
  InboxEntity toEntity(InboxEntry entry);

  /**
   * @param entity entidad cargada
   * @return copia de aplicación de sus campos, o null si la entrada es null
   */
  InboxEntry fromEntity(InboxEntity entity);
}
