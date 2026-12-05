package com.discordia.user.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.model.AvatarPublication;
import com.discordia.user.application.port.out.*;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AvatarOutboxPublicationServiceTest {
  private final AvatarPublicationRepository repository = mock(AvatarPublicationRepository.class);
  private final AvatarMessagePublisher publisher = mock(AvatarMessagePublisher.class);
  private final AvatarOutboxPublicationService service =
      new AvatarOutboxPublicationService(
          repository, publisher, Duration.ofSeconds(10), Duration.ofMinutes(5));

  private AvatarPublication publication(int failures) {
    return new AvatarPublication(
        UUID.randomUUID(), UUID.randomUUID(), "type", "exchange", "route", "{}", failures);
  }

  @Test
  void confirmsOnlyAfterBrokerAcceptance() {
    var publication = publication(0);
    assertThat(service.publish(publication)).isZero();
    var order = inOrder(publisher, repository);
    order.verify(publisher).publish(publication);
    order.verify(repository).confirm(publication);
    verify(repository, never()).fail(any(), any());
  }

  @Test
  void failurePreservesMessageAndSchedulesBoundedBackoff() {
    for (int failures = 0; failures < 8; failures++) {
      var publication = publication(failures);
      doThrow(new IllegalStateException("technical")).when(publisher).publish(publication);
      var delay = publication.retryDelay(Duration.ofSeconds(10), Duration.ofMinutes(5));
      when(repository.fail(publication, delay)).thenReturn(true);
      assertThat(service.publish(publication)).isEqualTo(failures + 1);
      assertThat(delay).isEqualTo(Duration.ofSeconds(Math.min(300, 10L << failures)));
      verify(repository, never()).confirm(publication);
    }
  }

  @Test
  void staleClaimDoesNotRecordAnotherFailure() {
    var publication = publication(Integer.MAX_VALUE);
    doThrow(new IllegalStateException("technical")).when(publisher).publish(publication);
    assertThat(service.publish(publication)).isZero();
    assertThat(publication.retryDelay(Duration.ofSeconds(10), Duration.ofMinutes(5)))
        .isEqualTo(Duration.ofMinutes(5));
  }
}
