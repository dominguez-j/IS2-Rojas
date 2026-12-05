package com.discordia.bis.adapter.out.scheduled.validation;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ImageValidationAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class ValidationDispatchTrigger extends BrokerTaskDispatchTrigger {
  public ValidationDispatchTrigger(ImageValidationAdapterService service) {
    super(
        BrokerTaskFlow.VALIDATE_IMAGE, service::wakeValidation, service.startValidationRecovery());
  }
}
