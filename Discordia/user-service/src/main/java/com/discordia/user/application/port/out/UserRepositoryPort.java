package com.discordia.user.application.port.out;

import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;
import java.util.Optional;

public interface UserRepositoryPort {
  User create(User user);

  User save(User user);

  Optional<User> findByEmail(String email);

  Optional<User> findByUsername(Username username);

  List<User> findByUsernames(List<Username> usernames);

  AdminUserPage searchActiveAccounts(String query, AccountStatus accountStatus, int page, int size);
}
