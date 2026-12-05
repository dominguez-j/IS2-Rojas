package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.persistence.entity.WorkerTaskEntity;
import com.discordia.bis.application.model.valueObject.WorkerTask;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/** Convierte tareas sin reclamar ni renovar su reserva; la vigencia se comprueba en repositorio. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface WorkerTaskEntityMapper {
  /**
   * @param task tarea completa; no usar para saltar las precondiciones de actualización por token
   * @return entidad sin persistir, o null para entrada null
   */
  WorkerTaskEntity toEntity(WorkerTask task);

  /**
   * @param entity tarea cargada
   * @return copia de aplicación incluyendo reserva y estado, o null para entrada null
   */
  WorkerTask fromEntity(WorkerTaskEntity entity);
}
