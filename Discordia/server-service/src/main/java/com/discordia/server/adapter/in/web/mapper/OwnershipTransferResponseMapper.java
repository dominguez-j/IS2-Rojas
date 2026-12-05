package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.ownership.OwnershipTransferResponse;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce una transferencia de propiedad, con el nombre de su servidor, al DTO de la API. */
@Mapper(componentModel = "spring")
public interface OwnershipTransferResponseMapper {
  @Mapping(target = "transferId", source = "transfer.transferId")
  @Mapping(target = "serverId", source = "transfer.serverId")
  @Mapping(target = "fromUsername", source = "transfer.fromUsername")
  @Mapping(target = "toUsername", source = "transfer.toUsername")
  @Mapping(target = "status", source = "transfer.status")
  @Mapping(target = "createdAt", source = "transfer.createdAt")
  @Mapping(target = "respondedAt", source = "transfer.respondedAt")
  OwnershipTransferResponse toResponse(OwnershipTransferDetail detail);
}
