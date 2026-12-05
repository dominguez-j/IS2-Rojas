package com.discordia.server.adapter.out.persistence.channel;

import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.domain.model.Channel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ChannelRepositoryAdapter implements ChannelRepositoryPort {

  private final ChannelRepository repository;
  private final ChannelMapper mapper;

  public ChannelRepositoryAdapter(ChannelRepository repository, ChannelMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public Channel save(Channel channel) {
    ChannelEntity entity = mapper.toEntity(channel);
    ChannelEntity savedEntity = repository.save(entity);
    return mapper.toDomain(savedEntity);
  }

  @Override
  public Optional<Channel> findById(UUID channelId) {
    return repository.findByChannelIdAndDeletedAtIsNull(channelId).map(mapper::toDomain);
  }

  @Override
  public boolean existsByNameAndServerIdAndCategoryId(String name, UUID serverId, UUID categoryId) {
    return repository.existsByNameAndServerIdAndCategoryIdAndDeletedAtIsNull(
        name, serverId, categoryId);
  }

  @Override
  public boolean existsByNameAndServerIdAndCategoryIdIsNull(String name, UUID serverId) {
    return repository.existsByNameAndServerIdAndCategoryIdIsNullAndDeletedAtIsNull(name, serverId);
  }

  @Override
  public int findMaxPositionByServerIdAndCategoryId(UUID serverId, UUID categoryId) {
    return repository.findMaxPositionByServerIdAndCategoryId(serverId, categoryId);
  }

  @Override
  public int findMaxPositionByServerIdAndCategoryIdIsNull(UUID serverId) {
    return repository.findMaxPositionByServerIdAndCategoryIdIsNull(serverId);
  }

  @Override
  public void unassignCategory(UUID categoryId, String updatedBy) {
    repository.unassignCategory(categoryId, updatedBy, Instant.now());
  }

  @Override
  public void deleteById(UUID channelId) {
    repository.hardDeleteById(channelId);
  }

  @Override
  public void softDeleteByServerId(UUID serverId, String updatedBy) {
    repository.softDeleteByServerId(serverId, updatedBy, Instant.now());
  }

  @Override
  public List<Channel> findByServerId(UUID serverId) {
    return repository.findByServerIdAndDeletedAtIsNull(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Channel> findByServerIdAndCategoryId(UUID serverId, UUID categoryId) {
    return repository
        .findByServerIdAndCategoryIdAndDeletedAtIsNullOrderByPositionAsc(serverId, categoryId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Channel> findByServerIdAndCategoryIdIsNull(UUID serverId) {
    return repository
        .findByServerIdAndCategoryIdIsNullAndDeletedAtIsNullOrderByPositionAsc(serverId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
