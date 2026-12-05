package com.discordia.server.adapter.in.scheduling;

import com.discordia.server.application.usecase.server.ServerDeletionWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ServerDeletionScheduler {

  private final ServerDeletionWorker worker;

  @Scheduled(fixedDelayString = "${server-deletion.worker.poll-interval-ms:1000}")
  public void processPending() {
    try {
      worker.processPending();
    } catch (Exception exception) {
      log.warn("server_deletion_cleanup_failed", exception);
    }
  }
}
