package com.discordia.user.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

import com.discordia.user.domain.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserRepositoryAdapterTest {
  @Mock private UserRepository repository;
  @Mock private UserMapper mapper;
  @Mock private EntityManager entityManager;
  @InjectMocks private UserRepositoryAdapter adapter;

  private final User user = new User("owner@example.com", "owner", "password-hash");
  private final UserEntity entity = new UserEntity();

  @BeforeEach
  void setUp() {
    when(mapper.toEntity(user)).thenReturn(entity);
    when(mapper.toDomain(entity)).thenReturn(user);
  }

  @Test
  void shouldPersistAndFlushNewAccountWithoutMerging() {
    assertSame(user, adapter.create(user));

    var order = inOrder(entityManager);
    order.verify(entityManager).persist(entity);
    order.verify(entityManager).flush();
    verifyNoInteractions(repository);
  }

  @Test
  void shouldKeepSaveForExistingAccounts() {
    when(repository.save(entity)).thenReturn(entity);

    assertSame(user, adapter.save(user));

    verify(repository).save(entity);
    verifyNoInteractions(entityManager);
  }
}
