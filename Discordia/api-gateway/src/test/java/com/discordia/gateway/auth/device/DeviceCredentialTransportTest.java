package com.discordia.gateway.auth.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpCookie;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;

class DeviceCredentialTransportTest {

  @Test
  void disabledByDefaultWithoutDatabaseConfiguration() {
    new ApplicationContextRunner()
        .withUserConfiguration(DeviceAccountsConfiguration.class)
        .run(
            context ->
                assertThat(context).hasNotFailed().doesNotHaveBean(DeviceCredentialService.class));
  }

  @Test
  void cookieIsHostOnlyAndScopedToDeviceAuthentication() {
    var cookie = DeviceCredentialTransport.webCookie("credential", Duration.ofDays(90));
    assertThat(cookie.getName()).isEqualTo("__discordia_device");
    assertThat(cookie.getDomain()).isNull();
    assertThat(cookie.getPath()).isEqualTo("/api/v1/auth/device");
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Strict");
    assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(90));
  }

  @Test
  void readsOnlyTheDeviceCredentialFromTheSelectedTransport() {
    var web =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .cookie(
                new HttpCookie(DeviceCredentialTransport.WEB_COOKIE, "web"),
                new HttpCookie("__session", "legacy"))
            .build();
    var nativeRequest =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .header(DeviceCredentialTransport.NATIVE_HEADER, "native")
            .build();
    var legacy =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .cookie(new HttpCookie("__backoffice_session", "legacy"))
            .build();

    assertThat(DeviceCredentialTransport.read(web)).contains("web");
    assertThat(DeviceCredentialTransport.read(nativeRequest)).contains("native");
    assertThat(DeviceCredentialTransport.read(legacy)).isEmpty();
  }

  @Test
  void rejectsMixingTransportsAndDuplicateCredentials() {
    var mixed =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .cookie(new HttpCookie(DeviceCredentialTransport.WEB_COOKIE, "web"))
            .header(DeviceCredentialTransport.NATIVE_HEADER, "native")
            .build();
    var duplicateHeader =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .header(DeviceCredentialTransport.NATIVE_HEADER, "native", "other")
            .build();
    var duplicateCookie =
        MockServerHttpRequest.get(DeviceCredentialTransport.PATH)
            .cookie(
                new HttpCookie(DeviceCredentialTransport.WEB_COOKIE, "web"),
                new HttpCookie(DeviceCredentialTransport.WEB_COOKIE, "duplicate"))
            .build();

    assertThatThrownBy(() -> DeviceCredentialTransport.read(mixed))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> DeviceCredentialTransport.read(duplicateHeader))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> DeviceCredentialTransport.read(duplicateCookie))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
