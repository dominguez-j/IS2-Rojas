package com.discordia.bis.security;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.bis.application.exception.InvalidServiceIdentity;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.ServiceIdentityVerifier;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class AvatarUrlSecurityConfigurationTest {
  @Test
  void onlyTheConfiguredUserServiceSubjectCanUseAvatarRoutes() throws Exception {
    var config = mock(ConfigVault.class);
    when(config.avatarUrlAudience()).thenReturn("avatar-audience");
    when(config.avatarUrlCaller()).thenReturn("user-service");
    var verifier = mock(ServiceIdentityVerifier.class);
    when(verifier.verifySubject("user-token")).thenReturn("user-service");
    when(verifier.verifySubject("other-token")).thenReturn("other-service");
    when(verifier.verifySubject("invalid-token")).thenThrow(new InvalidServiceIdentity());
    try (var web = new AnnotationConfigWebApplicationContext()) {
      web.setServletContext(new MockServletContext());
      TestPropertySourceUtils.addInlinedPropertiesToEnvironment(web, "bis.avatar-url.enabled=true");
      web.addBeanFactoryPostProcessor(
          factory -> {
            factory.registerSingleton("configVault", config);
            factory.registerSingleton("serviceIdentityVerifier", verifier);
          });
      web.register(WebConfiguration.class, AvatarUrlSecurityConfiguration.class, TestRoutes.class);
      web.refresh();
      var mvc =
          MockMvcBuilders.webAppContextSetup(web)
              .addFilters(web.getBean("springSecurityFilterChain", Filter.class))
              .build();

      for (var path :
          new String[] {
            ContractVault.AVATAR_UPLOAD_PATH,
            ContractVault.AVATAR_DOWNLOAD_PATH,
            ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH
          }) {
        mvc.perform(get(path).header("Authorization", "Bearer user-token"))
            .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", "Bearer other-token"))
            .andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization", "Bearer invalid-token"))
            .andExpect(status().isUnauthorized());
      }
    }
  }

  @Configuration(proxyBeanMethods = false)
  @EnableWebSecurity
  @EnableWebMvc
  static class WebConfiguration {}

  @RestController
  static class TestRoutes {
    @GetMapping({
      ContractVault.AVATAR_UPLOAD_PATH,
      ContractVault.AVATAR_DOWNLOAD_PATH,
      ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH
    })
    String authorized() {
      return "ok";
    }
  }
}
