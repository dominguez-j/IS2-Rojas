package com.discordia.server.adapter.out.persistence.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RolePermissionRepositoryAdapterTest {

  @Mock private PermissionRoleRepository repository;

  @Mock private RolePermissionMapper mapper;

  @InjectMocks private RolePermissionRepositoryAdapter adapter;

  private static final Long ROLE_ID = 7L;

  @Test
  void shouldSaveAPermission() {
    RolePermission domain = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, "mateo");
    PermissionRoleEntity entity = entity("view_channels");

    when(mapper.toEntity(domain)).thenReturn(entity);
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toDomain(entity)).thenReturn(domain);

    RolePermission result = adapter.save(domain);

    assertThat(result).isEqualTo(domain);
    verify(repository).save(entity);
  }

  @Test
  void shouldReturnWithoutQueryingWhenThereAreNoRoles() {
    List<RolePermission> result = adapter.findByRoleIdIn(List.of());

    assertThat(result).isEmpty();
  }

  @Test
  void shouldFindTheActivePermissionsOfTheGivenRoles() {
    PermissionRoleEntity entity = entity("view_channels");
    RolePermission domain = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, "mateo");

    when(repository.findByIdRoleIdInAndDeletedAtIsNull(List.of(ROLE_ID)))
        .thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    List<RolePermission> result = adapter.findByRoleIdIn(List.of(ROLE_ID));

    assertThat(result).containsExactly(domain);
  }

  @Test
  void shouldFindAlsoTheRevokedPermissionsOfARole() {
    PermissionRoleEntity entity = entity("view_channels");
    RolePermission domain = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, "mateo");

    when(repository.findByIdRoleId(ROLE_ID)).thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    List<RolePermission> result = adapter.findAnyByRoleId(ROLE_ID);

    assertThat(result).containsExactly(domain);
    verify(repository).findByIdRoleId(ROLE_ID);
  }

  private PermissionRoleEntity entity(String permissionCode) {
    Instant now = Instant.now();
    return new PermissionRoleEntity(
        new PermissionRoleId(ROLE_ID, permissionCode), "mateo", now, "mateo", now, null, null);
  }
}
