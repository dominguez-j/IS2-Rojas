package com.discordia.bis.adapter.out.scheduled;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.out.scheduled.deletion.AvatarDeletionDispatchTrigger;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.result.PollingRegistrationResult;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class BrokerTaskDispatchTriggerTest {
  @Test
  void inheritedListenerWakesOnlyItsCommittedGroupAndClosesRecovery() {
    var service = mock(ImageDeletionAdapterService.class);
    var recovery = mock(PeriodicScheduler.Registration.class);
    when(service.startAvatarDeletionRecovery()).thenReturn(new PollingRegistrationResult(recovery));
    var avatar = UUID.randomUUID();
    try (var context = new AnnotationConfigApplicationContext()) {
      context.registerBean(ImageDeletionAdapterService.class, () -> service);
      context.register(
          TransactionalEventListenerFactory.class, AvatarDeletionDispatchTrigger.class);
      context.refresh();

      context.publishEvent(new BrokerTaskAdmitted(BrokerTaskFlow.AVATAR_DELETE, avatar));
      complete(
          context,
          new BrokerTaskAdmitted(BrokerTaskFlow.AVATAR_DELETE, avatar),
          TransactionSynchronization.STATUS_ROLLED_BACK);
      complete(
          context,
          new BrokerTaskAdmitted(BrokerTaskFlow.EMOJI_DELETE, UUID.randomUUID()),
          TransactionSynchronization.STATUS_COMMITTED);
      verify(service).startAvatarDeletionRecovery();
      verifyNoMoreInteractions(service);
      verifyNoInteractions(recovery);

      complete(
          context,
          new BrokerTaskAdmitted(BrokerTaskFlow.AVATAR_DELETE, avatar),
          TransactionSynchronization.STATUS_COMMITTED);
      verify(service).wakeAvatarDeletion(avatar);
    }
    verify(recovery).close();
  }

  private static void complete(
      AnnotationConfigApplicationContext context, BrokerTaskAdmitted event, int status) {
    TransactionSynchronizationManager.initSynchronization();
    TransactionSynchronizationManager.setActualTransactionActive(true);
    try {
      context.publishEvent(event);
      TransactionSynchronizationManager.getSynchronizations()
          .forEach(synchronization -> synchronization.afterCompletion(status));
    } finally {
      TransactionSynchronizationManager.clear();
    }
  }
}
