package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.moderation.ModerationAuditEntryResponse;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper(componentModel = "spring")
public interface ModerationAuditEntryResponseMapper {

  @Mapping(target = "action", source = "action", qualifiedByName = "actionCode")
  ModerationAuditEntryResponse toResponse(ModerationAuditEntry entry);

  @Named("actionCode")
  default String actionCode(ModerationAction action) {
    return action.code();
  }
}
