package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.model.valueObject.ThumbnailContract;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.ContractVault;
import org.mapstruct.*;

/** Traduce el snapshot al DTO sin crear identidades ni tomar decisiones de flujo. */
@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.ERROR,
    imports = {ContractVault.class, ThumbnailContract.class})
public interface ThumbnailMessageMapper {
  /**
   * @param job snapshot terminal publicable @return DTO sin URLs ni bytes; null para entrada null
   */
  @Mapping(
      target = "eventType",
      expression = "java(ThumbnailContract.of(job.kind()).getEventType())")
  @Mapping(target = "completedAt", expression = "java(job.completedAt().orElseThrow())")
  @Mapping(target = "outcome", expression = "java(job.state().name())")
  @Mapping(
      target = "thumbnailBucket",
      expression = "java(job.output().map(o -> o.version().bucket()).orElse(null))")
  @Mapping(
      target = "thumbnailObject",
      expression = "java(job.output().map(o -> o.version().object()).orElse(null))")
  @Mapping(
      target = "thumbnailGeneration",
      expression = "java(job.output().map(o -> o.version().generation()).orElse(null))")
  @Mapping(
      target = "contentType",
      expression = "java(job.output().isPresent() ? ContractVault.THUMBNAIL_CONTENT_TYPE : null)")
  @Mapping(
      target = "sizeBytes",
      expression = "java(job.output().map(o -> o.sizeBytes()).orElse(null))")
  @Mapping(target = "width", expression = "java(job.output().map(o -> o.width()).orElse(null))")
  @Mapping(target = "height", expression = "java(job.output().map(o -> o.height()).orElse(null))")
  @Mapping(target = "reason", expression = "java(job.reason().orElse(null))")
  ThumbnailMessage toMessage(ThumbnailJob job);
}
