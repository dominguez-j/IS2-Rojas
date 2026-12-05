package com.discordia.bis.application.usecase.outbox.dispatchOutbox;

import com.discordia.bis.application.port.out.PeriodicScheduler;

final class ScheduleOutboxRecoveryUseCaseImpl implements ScheduleOutboxRecoveryUseCase {
  private final OutboxTaskDispatcher dispatcher;

  ScheduleOutboxRecoveryUseCaseImpl(OutboxTaskDispatcher dispatcher) {
    this.dispatcher = dispatcher;
  }

  @Override
  public PeriodicScheduler.Registration handle() {
    return dispatcher.registerRecovery();
  }
}
