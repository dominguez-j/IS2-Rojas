package com.discordia.bis.adapter.out.scheduled.thumbnail;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class ThumbnailDispatchTrigger extends BrokerTaskDispatchTrigger {
  public ThumbnailDispatchTrigger(ThumbnailAdapterService service) {
    super(
        BrokerTaskFlow.GENERATE_THUMBNAIL,
        service::wakeThumbnail,
        service.startThumbnailRecovery());
  }
}
