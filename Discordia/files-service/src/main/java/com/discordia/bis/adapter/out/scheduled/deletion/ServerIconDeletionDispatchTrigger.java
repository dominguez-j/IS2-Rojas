package com.discordia.bis.adapter.out.scheduled.deletion;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class ServerIconDeletionDispatchTrigger extends BrokerTaskDispatchTrigger {
  public ServerIconDeletionDispatchTrigger(ImageDeletionAdapterService service) {
    super(
        BrokerTaskFlow.SERVER_ICON_DELETE,
        service::wakeServerIconDeletion,
        service.startServerIconDeletionRecovery());
  }
}
