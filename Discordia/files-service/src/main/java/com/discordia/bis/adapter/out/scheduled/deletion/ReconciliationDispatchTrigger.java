package com.discordia.bis.adapter.out.scheduled.deletion;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class ReconciliationDispatchTrigger extends BrokerTaskDispatchTrigger {
  public ReconciliationDispatchTrigger(ImageDeletionAdapterService service) {
    super(
        BrokerTaskFlow.RECONCILE,
        service::wakeReconciliation,
        service.startReconciliationRecovery());
  }
}
