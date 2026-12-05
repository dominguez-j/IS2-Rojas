package com.discordia.user.configuration;

import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.in.CreateUserUseCase;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.usecase.CreateUserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ProfileConfiguration {
  @Bean
  CreateUserUseCase createUserUseCase(
      UserRepositoryPort userRepository,
      PasswordHasher passwordHasher,
      CreateUserProfileCommandHandler createProfile) {
    CreateUserService service =
        new CreateUserService(userRepository, passwordHasher, createProfile);
    return new TransactionalCreateUserUseCase(service);
  }
}
