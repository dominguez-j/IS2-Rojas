package com.discordia.user.adapter.out.persistence.mapper.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarUploadEntity;
import com.discordia.user.domain.contract.AvatarContractVault;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import com.discordia.user.domain.model.valueObject.Username;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Reconstruye intentos con sus invariantes y conserva el recorte declarado en todas las
 * transiciones.
 */
@Mapper(componentModel = "spring", imports = AvatarContractVault.class)
public interface AvatarUploadMapper {
  /**
   * Copia un intento válido a columnas de persistencia, incluidos todos los campos del recorte.
   *
   * @param upload intento validado o null
   * @return entidad con los mismos datos, o null
   */
  @Mapping(target = "username", source = "owner.value")
  @Mapping(target = "contentType", source = "contentType.value")
  @Mapping(target = "status", expression = "java(upload.status().name())")
  @Mapping(target = "sourceGeneration", source = "validation.source.generation")
  @Mapping(target = "uploadedAt", source = "validation.uploadedAt")
  @Mapping(target = "validatedAt", source = "validation.validatedAt")
  @Mapping(
      target = "validationOutcome",
      expression =
          "java(upload.validation() == null ? null : (upload.validation().approved() ? AvatarContractVault.APPROVED : AvatarContractVault.REJECTED))")
  @Mapping(target = "validatedBucket", source = "validation.target.bucket")
  @Mapping(target = "validatedObject", source = "validation.target.name")
  @Mapping(target = "validatedGeneration", source = "validation.target.generation")
  @Mapping(target = "validatedContentType", source = "validation.contentType.value")
  @Mapping(target = "sizeBytes", source = "validation.sizeBytes")
  @Mapping(target = "rejectionReason", source = "validation.reason")
  @Mapping(target = "cropWidth", source = "crop.width")
  @Mapping(target = "cropHeight", source = "crop.height")
  @Mapping(target = "cropCenterX", source = "crop.centerX")
  @Mapping(target = "cropCenterY", source = "crop.centerY")
  @Mapping(target = "cropRadius", source = "crop.radius")
  AvatarUploadEntity toEntity(AvatarUpload upload);

  /**
   * Reconstruye un intento sin consultar la base ni modificar la entidad.
   *
   * @param entity entidad no nula, con datos completos y coherentes
   * @return intento que satisface sus invariantes, con recorte ausente si todas sus columnas son
   *     null
   * @throws com.discordia.user.domain.exception.InvalidAvatarCropException si el recorte almacenado
   *     es parcial o inválido
   */
  default AvatarUpload toDomain(AvatarUploadEntity entity) {
    AvatarValidation validation =
        entity.getValidationOutcome() == null
            ? null
            : new AvatarValidation(
                AvatarContractVault.APPROVED.equals(entity.getValidationOutcome()),
                new AvatarObject(
                    entity.getPendingBucket(),
                    entity.getPendingObject(),
                    entity.getSourceGeneration()),
                entity.getValidatedGeneration() == null
                    ? null
                    : new AvatarObject(
                        entity.getValidatedBucket(),
                        entity.getValidatedObject(),
                        entity.getValidatedGeneration()),
                entity.getValidatedContentType() == null
                    ? null
                    : new AvatarContentType(entity.getValidatedContentType()),
                entity.getSizeBytes(),
                entity.getUploadedAt(),
                entity.getValidatedAt(),
                entity.getRejectionReason());
    return new AvatarUpload(
        entity.getUploadId(),
        new Username(entity.getUsername()),
        entity.getRequestSequence(),
        new AvatarContentType(entity.getContentType()),
        entity.getPendingBucket(),
        entity.getPendingObject(),
        entity.getRequestedAt(),
        entity.getUrlExpiresAt(),
        entity.getConfirmationDeadline(),
        AvatarUploadStatus.valueOf(entity.getStatus()),
        entity.getStatusReason(),
        validation,
        entity.getCancelledAt(),
        entity.getCropWidth() == null
                && entity.getCropHeight() == null
                && entity.getCropCenterX() == null
                && entity.getCropCenterY() == null
                && entity.getCropRadius() == null
            ? null
            : new AvatarCrop(
                entity.getCropWidth(),
                entity.getCropHeight(),
                entity.getCropCenterX(),
                entity.getCropCenterY(),
                entity.getCropRadius()));
  }
}
