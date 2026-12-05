package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarDeletionInboxRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarDeletionRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarOutboxRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarSettingsRepository;
import com.discordia.user.application.port.out.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.*;

/** Shares the expensive Spring context while keeping each workflow's fixtures independent. */
@SpringBootTest(
    properties = {"outbox.poll-interval-ms=3600000", "avatar.publication.enabled=false"})
@AutoConfigureMockMvc
abstract class AvatarIntegrationSupport {
  @MockitoBean protected SignedUrlProvider signedUrls;
  @MockitoSpyBean protected AvatarCleanupPort cleanup;
  @Autowired protected AvatarSettingsRepository avatarSettings;
  @Autowired protected AvatarDeletionRepository avatarDeletions;
  @Autowired protected AvatarDeletionInboxRepository avatarDeletionInbox;

  @Autowired protected AvatarOutboxRepository avatarOutbox;

  @BeforeEach
  void clearSettingsBeforeTest() {
    avatarOutbox.deleteAll();
    avatarDeletionInbox.deleteAll();
    avatarDeletions.deleteAll();
    avatarSettings.deleteAll();
  }

  @AfterEach
  void clearSettingsAfterTest() {
    avatarOutbox.deleteAll();
    avatarDeletionInbox.deleteAll();
    avatarDeletions.deleteAll();
    avatarSettings.deleteAll();
  }
}
