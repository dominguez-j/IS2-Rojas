package com.discordia.bis.adapter.out.scheduled.deletion;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class AvatarDeletionDispatchTrigger extends BrokerTaskDispatchTrigger {
  public AvatarDeletionDispatchTrigger(ImageDeletionAdapterService service) {
    super(
        BrokerTaskFlow.AVATAR_DELETE,
        service::wakeAvatarDeletion,
        service.startAvatarDeletionRecovery());
  }
}
