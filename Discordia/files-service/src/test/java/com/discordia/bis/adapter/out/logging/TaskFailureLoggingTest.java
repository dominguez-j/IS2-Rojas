package com.discordia.bis.adapter.out.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.discordia.bis.adapter.out.scheduled.BoundedTaskExecutor;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.result.TaskClaimsResult;
import com.discordia.bis.application.usecase.task.pollTasks.PollTasksUseCaseImpl;
import java.net.UnknownHostException;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class TaskFailureLoggingTest {
  @Test
  void asynchronousFailureRetainsClaimIdentityAndExplainsRootCause() throws Exception {
    var logger = (Logger) LoggerFactory.getLogger(BoundedTaskExecutor.class);
    var queue = new LinkedBlockingQueue<ILoggingEvent>();
    var appender =
        new AppenderBase<ILoggingEvent>() {
          @Override
          protected void append(ILoggingEvent event) {
            queue.add(event);
          }
        };
    appender.start();
    logger.addAppender(appender);
    var claim =
        new TaskClaim(
            UUID.randomUUID(),
            TaskKind.PUBLISH_OUTBOX,
            "private-payload",
            UUID.randomUUID(),
            Instant.now().plusSeconds(60));
    try (var executor = new BoundedTaskExecutor(1)) {
      new PollTasksUseCaseImpl()
          .handle(
              TaskPollingFlow.OUTBOX,
              executor,
              (capacity, owner, lease) -> new TaskClaimsResult(List.of(claim)),
              ignored -> {
                throw new PersistenceFailure(new UnknownHostException("private-db-host"));
              },
              "worker",
              Duration.ofMinutes(2));
      var event = queue.poll(5, TimeUnit.SECONDS);
      assertThat(event).isNotNull();
      var fields =
          event.getKeyValuePairs().stream()
              .collect(Collectors.toMap(pair -> pair.key, pair -> pair.value));
      assertThat(fields)
          .containsEntry("task_id", claim.taskId())
          .containsEntry("task_kind", "PUBLISH_OUTBOX")
          .containsEntry("error.cause.type", "UnknownHostException");
      assertThat(fields.get("error.description").toString()).contains("DNS");
      assertThat(fields.toString()).doesNotContain("private-payload", "private-db-host");
      assertThat(event.getThrowableProxy()).isNull();
    } finally {
      logger.detachAppender(appender);
      appender.stop();
    }
  }
}
