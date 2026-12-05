package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.Channel;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelRepositoryPort {
  Channel save(Channel channel);

  Optional<Channel> findById(UUID channelId);

  List<Channel> findByServerId(UUID serverId);

  List<Channel> findByServerIdAndCategoryId(UUID serverId, UUID categoryId);

  List<Channel> findByServerIdAndCategoryIdIsNull(UUID serverId);

  boolean existsByNameAndServerIdAndCategoryId(String name, UUID serverId, UUID categoryId);

  boolean existsByNameAndServerIdAndCategoryIdIsNull(String name, UUID serverId);

  int findMaxPositionByServerIdAndCategoryId(UUID serverId, UUID categoryId);

  int findMaxPositionByServerIdAndCategoryIdIsNull(UUID serverId);

  void unassignCategory(UUID categoryId, String updatedBy);

  void deleteById(UUID channelId);

  void softDeleteByServerId(UUID serverId, String updatedBy);
}
