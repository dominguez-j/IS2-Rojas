package com.discordia.server.adapter.out.persistence.channel;

import com.discordia.server.domain.model.Channel;
import org.mapstruct.Mapper;

/** Traduce entre el modelo de dominio y la entidad JPA de canales. */
@Mapper(componentModel = "spring")
public interface ChannelMapper {
  ChannelEntity toEntity(Channel domain);

  Channel toDomain(ChannelEntity entity);
}
