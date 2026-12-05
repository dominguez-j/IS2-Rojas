package com.discordia.bis.application.model.factory.uploadControl;

import com.discordia.bis.application.model.valueObject.UploadControl;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class UploadControlFactoryImpl implements UploadControlFactory {
  @Override
  public UploadControl empty(UUID uploadId) {
    return new UploadControl(uploadId, null, null, null, null, null);
  }
}
