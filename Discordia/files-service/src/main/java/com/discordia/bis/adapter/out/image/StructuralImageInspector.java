package com.discordia.bis.adapter.out.image;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.adapter.out.image.validator.DownloadedImageValidator;
import com.discordia.bis.adapter.out.image.validator.ImageDimensionValidator;
import com.discordia.bis.adapter.out.image.validator.ImageHeaderValidator;
import com.discordia.bis.adapter.out.image.validator.ImageKindFormatValidator;
import com.discordia.bis.adapter.out.image.validator.ImagePixelCountValidator;
import com.discordia.bis.adapter.out.image.validator.ImageSignatureValidator;
import com.discordia.bis.adapter.out.image.validator.ImageSizeValidator;
import com.discordia.bis.adapter.out.image.validator.ImageStructureValidator;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ImageInspector;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.policy.factory.ImageFormatPolicyFactoryImpl;
import com.discordia.bis.domain.policy.image.DimensionLimitValidator;
import com.discordia.bis.domain.policy.image.GifStructurePolicy;
import com.discordia.bis.domain.policy.image.ImageAnimationPolicy;
import com.discordia.bis.domain.policy.image.JpegStructurePolicy;
import com.discordia.bis.domain.policy.image.PixelCountValidator;
import com.discordia.bis.domain.policy.image.PngStructurePolicy;
import com.discordia.bis.domain.policy.image.WebpStructurePolicy;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class StructuralImageInspector implements ImageInspector {
  private final DownloadedImageValidator downloadedValidator = new DownloadedImageValidator();
  private final ImageStructureValidator structureValidator = new ImageStructureValidator();
  private final ImageHeaderValidator headerValidator = new ImageHeaderValidator();
  private final ImageSignatureValidator signatureValidator;
  private final ImageDimensionValidator dimensionsValidator;
  private final ImagePixelCountValidator pixelsValidator;

  public StructuralImageInspector(ConfigVault config) {
    signatureValidator =
        new ImageSignatureValidator(
            new ImageFormatPolicyFactoryImpl(
                List.of(
                    new PngStructurePolicy(),
                    new JpegStructurePolicy(),
                    new WebpStructurePolicy(),
                    new GifStructurePolicy())));
    dimensionsValidator =
        new ImageDimensionValidator(new DimensionLimitValidator(config.validationMaxDimension()));
    pixelsValidator =
        new ImagePixelCountValidator(new PixelCountValidator(config.validationMaxPixels()));
  }

  @Override
  public ImageValidation inspect(SourceImage source, UploadKind kind) {
    try {
      var inspection =
          new ImageInspection(source)
              .apply(new ImageSizeValidator(kind))
              .apply(downloadedValidator)
              .apply(signatureValidator)
              .apply(new ImageKindFormatValidator(kind))
              .apply(structureValidator)
              .apply(headerValidator)
              .apply(dimensionsValidator)
              .apply(pixelsValidator);
      return ImageValidation.approved(
          kind,
          inspection.header().format().getContentType(),
          source.size(),
          ImageAnimationPolicy.isAnimated(source.bytes()));
    } catch (ImageInspectionRejected rejected) {
      return ImageValidation.rejected(rejected.getReason(), source.size());
    }
  }
}
