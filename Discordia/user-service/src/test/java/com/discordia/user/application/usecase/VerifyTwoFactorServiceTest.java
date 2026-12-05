package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.SecretCipherPort;
import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.TwoFactorVerification;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.RecoveryCode;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VerifyTwoFactorServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-09T12:00:00Z");

  private UserRepositoryPort users;
  private TwoFactorRepositoryPort twoFactors;
  private RecoveryCodeRepositoryPort recoveryCodes;
  private PasswordHasher passwordHasher;
  private TwoFactorCodePort codes;
  private VerifyTwoFactorService service;

  @BeforeEach
  void setUp() {
    users = mock(UserRepositoryPort.class);
    twoFactors = mock(TwoFactorRepositoryPort.class);
    recoveryCodes = mock(RecoveryCodeRepositoryPort.class);
    passwordHasher = mock(PasswordHasher.class);
    codes = mock(TwoFactorCodePort.class);
    SecretCipherPort cipher = mock(SecretCipherPort.class);
    service =
        new VerifyTwoFactorService(
            users,
            twoFactors,
            recoveryCodes,
            passwordHasher,
            codes,
            cipher,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(cipher.decrypt("cipher")).thenReturn("SECRET");
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(codes.matchingStep(any(), any(), any())).thenReturn(OptionalLong.empty());
    when(codes.matchingStep("SECRET", "123456", NOW)).thenReturn(OptionalLong.of(101L));
  }

  @Test
  void shouldAcceptAValidTotpCodeAndRememberItsWindow() {
    stored(enabled(100L));
    when(recoveryCodes.findUnusedByUsername(TEST_USER)).thenReturn(List.of());

    TwoFactorVerification result = service.execute(new VerifyTwoFactorCommand(TEST_USER, "123456"));

    assertThat(result.identity().username()).isEqualTo(TEST_USER);
    assertThat(result.recoveryCodeUsed()).isFalse();
    ArgumentCaptor<TwoFactor> saved = ArgumentCaptor.forClass(TwoFactor.class);
    verify(twoFactors).save(saved.capture());
    assertThat(saved.getValue().lastUsedStep()).isEqualTo(101L);
  }

  @Test
  void shouldRejectACodeAlreadyUsedInItsWindow() {
    stored(enabled(101L));

    assertThatThrownBy(() -> service.execute(new VerifyTwoFactorCommand(TEST_USER, "123456")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);
    verify(twoFactors, never()).save(any());
  }

  @Test
  void shouldRejectAWrongCode() {
    stored(enabled(100L));

    assertThatThrownBy(() -> service.execute(new VerifyTwoFactorCommand(TEST_USER, "654321")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);
  }

  @Test
  void shouldConsumeARecoveryCodeAndReportHowManyRemain() {
    stored(enabled(100L));
    RecoveryCode first = RecoveryCode.issue(TEST_USER, "hash-1", NOW);
    RecoveryCode second = RecoveryCode.issue(TEST_USER, "hash-2", NOW);
    when(recoveryCodes.findUnusedByUsername(TEST_USER)).thenReturn(List.of(first, second));
    when(passwordHasher.matches("k7mq-2xpd", "hash-2")).thenReturn(true);

    TwoFactorVerification result =
        service.execute(new VerifyTwoFactorCommand(TEST_USER, "K7MQ 2XPD"));

    assertThat(result.recoveryCodeUsed()).isTrue();
    assertThat(result.remainingRecoveryCodes()).isEqualTo(1);
    ArgumentCaptor<RecoveryCode> used = ArgumentCaptor.forClass(RecoveryCode.class);
    verify(recoveryCodes).save(used.capture());
    assertThat(used.getValue().codeId()).isEqualTo(second.codeId());
    assertThat(used.getValue().isUsed()).isTrue();
  }

  @Test
  void shouldRejectAnUnknownRecoveryCode() {
    stored(enabled(100L));
    when(recoveryCodes.findUnusedByUsername(TEST_USER))
        .thenReturn(List.of(RecoveryCode.issue(TEST_USER, "hash-1", NOW)));

    assertThatThrownBy(() -> service.execute(new VerifyTwoFactorCommand(TEST_USER, "aaaa-bbbb")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);
    verify(recoveryCodes, never()).save(any());
  }

  @Test
  void shouldRejectWhenTwoFactorIsNotEnabled() {
    when(twoFactors.findByUsernameForUpdate(TEST_USER))
        .thenReturn(Optional.of(TwoFactor.pending(TEST_USER, "cipher", NOW)));

    assertThatThrownBy(() -> service.execute(new VerifyTwoFactorCommand(TEST_USER, "123456")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);
  }

  @Test
  void shouldRejectSuspendedAccounts() {
    stored(enabled(100L));
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.SUSPENDED)));

    assertThatThrownBy(() -> service.execute(new VerifyTwoFactorCommand(TEST_USER, "123456")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);
  }

  private void stored(TwoFactor twoFactor) {
    when(twoFactors.findByUsernameForUpdate(TEST_USER)).thenReturn(Optional.of(twoFactor));
  }

  private TwoFactor enabled(long lastUsedStep) {
    return TwoFactor.pending(TEST_USER, "cipher", NOW).enable(lastUsedStep, NOW);
  }

  private User user(AccountStatus status) {
    return new User(
        "test@example.com",
        TEST_USER,
        "password-hash",
        status,
        PlatformRole.USER,
        NOW,
        null,
        null,
        null,
        null);
  }
}
