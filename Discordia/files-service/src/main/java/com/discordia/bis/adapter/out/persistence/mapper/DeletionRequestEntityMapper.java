package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.DeletionRequestEntity;
import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.DeletionResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Mapea obligación, comando y resultado sin decidir estados ni generar recibos o tareas. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DeletionRequestEntityMapper {
  /**
   * @param request comando válido de una obligación nueva
   * @param familyLocations familia interna JSON ya resuelta
   * @return entidad sin persistir; el llamador asigna ACTIVE únicamente al insertarla
   */
  @Mapping(target = "latestRequestNo", source = "request.requestNo")
  @Mapping(target = "locations", source = "familyLocations")
  @Mapping(target = "state", ignore = true)
  @Mapping(target = "completedAt", ignore = true)
  @Mapping(target = "scope", ignore = true)
  @Mapping(target = "upload", ignore = true)
  DeletionRequestEntity toEntityWithLocations(DeletionRequest request, String familyLocations);

  /**
   * @param entity obligación COMPLETED con fecha de cierre
   * @return datos para confirmar su baja, o null para entrada null; no crea un evento
   */
  DeletionResult fromEntityToResult(DeletionRequestEntity entity);

  /**
   * @param entity obligación cargada
   * @return copia de aplicación con su estado y familia persistida, o null para entrada null
   */
  DeletionObligation fromEntityToObligation(DeletionRequestEntity entity);
}
