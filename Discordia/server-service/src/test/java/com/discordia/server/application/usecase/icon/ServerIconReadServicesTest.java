package com.discordia.server.application.usecase.icon;

import static com.discordia.server.application.usecase.icon.IconTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.CROP;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.MEMBER;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.NOW;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.OWNER;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.SERVER_ID;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.pending;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.server;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.icon.SignedServerIconRead;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServerIconReadServicesTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private ServerIconUploadRepositoryPort uploads;
  private ServerIconImageStoragePort storage;
  private ServerIconViews views;

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    members = mock(ServerMemberRepositoryPort.class);
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(true);
    uploads = mock(ServerIconUploadRepositoryPort.class);
    storage = mock(ServerIconImageStoragePort.class);
    when(storage.readUrl("server-icons/a")).thenReturn(read("a", 3600));
    when(storage.readUrl("thumbnails/a.webp")).thenReturn(read("t", 1800));
    views = new ServerIconViews(storage);
  }

  @Test
  void membersSeeTheOriginalAndTheThumbnailWithTheEarliestExpiry() {
    var icon = icon().withThumbnail(true, "thumbnails/a.webp");
    when(uploads.findCurrentByServerId(SERVER_ID)).thenReturn(Optional.of(icon));

    var view = get().execute(SERVER_ID, MEMBER).orElseThrow();

    assertThat(view.imageUrl()).isEqualTo("https://signed/a");
    assertThat(view.thumbnailUrl()).isEqualTo("https://signed/t");
    assertThat(view.urlsExpireAt()).isEqualTo(NOW.plusSeconds(1800));
    assertThat(view.crop()).isEqualTo(CROP);
  }

  @Test
  void withoutThumbnailOnlyTheOriginalIsSigned() {
    when(uploads.findCurrentByServerId(SERVER_ID)).thenReturn(Optional.of(icon()));

    var view = get().execute(SERVER_ID, MEMBER).orElseThrow();

    assertThat(view.thumbnailUrl()).isNull();
    assertThat(view.urlsExpireAt()).isEqualTo(NOW.plusSeconds(3600));
  }

  @Test
  void anIconlessServerHasNoViewAndOutsidersAreDenied() {
    when(uploads.findCurrentByServerId(SERVER_ID)).thenReturn(Optional.empty());

    assertThat(get().execute(SERVER_ID, MEMBER)).isEmpty();
    assertThatThrownBy(() -> get().execute(SERVER_ID, "intruso"))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void theListSignsOnlyTheThumbnailWhenThereIsOne() {
    var withThumbnail = icon().withThumbnail(true, "thumbnails/a.webp");
    var other = UUID.randomUUID();
    when(members.findActiveServerIdsByUsername(MEMBER)).thenReturn(List.of(SERVER_ID, other));
    when(uploads.findCurrentByServerIds(List.of(SERVER_ID, other)))
        .thenReturn(List.of(withThumbnail));
    var service = new ListServerIconsService(members, uploads, views);

    var icons = service.execute(MEMBER);

    assertThat(icons).hasSize(1);
    assertThat(icons.get(0).imageUrl()).isNull();
    assertThat(icons.get(0).thumbnailUrl()).isEqualTo("https://signed/t");
    verify(storage, never()).readUrl("server-icons/a");
  }

  @Test
  void theListFallsBackToTheOriginalAndSkipsUsersWithoutServers() {
    when(members.findActiveServerIdsByUsername(MEMBER)).thenReturn(List.of(SERVER_ID));
    when(uploads.findCurrentByServerIds(List.of(SERVER_ID))).thenReturn(List.of(icon()));
    when(members.findActiveServerIdsByUsername("solo")).thenReturn(List.of());
    var service = new ListServerIconsService(members, uploads, views);

    assertThat(service.execute(MEMBER).get(0).imageUrl()).isEqualTo("https://signed/a");
    assertThat(service.execute("solo")).isEmpty();
    verify(uploads, never()).findCurrentByServerIds(List.of());
  }

  @Test
  void theOwnerCanFollowAnUpload() {
    var upload = pending(NOW);
    when(uploads.findByIdAndServerId(upload.uploadId(), SERVER_ID)).thenReturn(Optional.of(upload));
    var service = new GetServerIconUploadService(servers, uploads);

    assertThat(service.execute(SERVER_ID, upload.uploadId(), OWNER)).isEqualTo(upload);
    assertThatThrownBy(() -> service.execute(SERVER_ID, UUID.randomUUID(), OWNER))
        .isInstanceOf(ServerIconNotFoundException.class);
    assertThatThrownBy(() -> service.execute(SERVER_ID, upload.uploadId(), MEMBER))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  private GetServerIconService get() {
    var verifier =
        new ServerPermissionVerifier(
            members,
            mock(MemberRoleRepositoryPort.class),
            mock(RolePermissionRepositoryPort.class),
            mock(ServerMuteRepositoryPort.class),
            servers,
            CLOCK);
    return new GetServerIconService(verifier, uploads, views);
  }

  private static com.discordia.server.domain.model.ServerIconUpload icon() {
    return pending(NOW).approveAndSelect("server-icons/a", "image/png", 10);
  }

  private static SignedServerIconRead read(String name, long ttlSeconds) {
    return new SignedServerIconRead("https://signed/" + name, NOW.plusSeconds(ttlSeconds));
  }
}
