package com.discordia.bis.security;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.bis.application.exception.InvalidServiceIdentity;
import com.discordia.bis.application.port.out.ConfigVault;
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

class MessageUploadSecurityConfigurationTest {
  @Test
  void authorizesVerifiedSubjectsOnlyForTheirOwnRoutes() throws Exception {
    var config = mock(ConfigVault.class);
    when(config.messageUploadAudience()).thenReturn("upload-audience");
    when(config.messageUploadCaller()).thenReturn("messaging");
    when(config.messageDownloadGatewaySubject()).thenReturn("gateway");
    var verifier = mock(ServiceIdentityVerifier.class);
    when(verifier.verifySubject("ms-token")).thenReturn("messaging");
    when(verifier.verifySubject("gateway-token")).thenReturn("gateway");
    when(verifier.verifySubject("invalid-token")).thenThrow(new InvalidServiceIdentity());
    try (var web = new AnnotationConfigWebApplicationContext()) {
      web.setServletContext(new MockServletContext());
      TestPropertySourceUtils.addInlinedPropertiesToEnvironment(
          web, "bis.message-upload.enabled=true");
      web.addBeanFactoryPostProcessor(
          factory -> {
            factory.registerSingleton("configVault", config);
            factory.registerSingleton("serviceIdentityVerifier", verifier);
          });
      web.register(
          WebConfiguration.class, MessageUploadSecurityConfiguration.class, TestRoutes.class);
      web.refresh();
      var mvc =
          MockMvcBuilders.webAppContextSetup(web)
              .addFilters(web.getBean("springSecurityFilterChain", Filter.class))
              .build();
      var reserve = "/internal/v1/message-uploads";
      var download = "/api/v1/attachments/test/download";
      mvc.perform(get(reserve).header("Authorization", "Bearer ms-token"))
          .andExpect(status().isOk());
      mvc.perform(get(download).header("Authorization", "Bearer gateway-token"))
          .andExpect(status().isOk());
      mvc.perform(get(download).header("Authorization", "Bearer ms-token"))
          .andExpect(status().isForbidden());
      mvc.perform(get(reserve).header("Authorization", "Bearer gateway-token"))
          .andExpect(status().isForbidden());
      mvc.perform(get(reserve).header("Authorization", "Bearer invalid-token"))
          .andExpect(status().isUnauthorized());
    }
  }

  @Configuration(proxyBeanMethods = false)
  @EnableWebSecurity
  @EnableWebMvc
  static class WebConfiguration {}

  @RestController
  static class TestRoutes {
    @GetMapping({"/internal/v1/message-uploads", "/api/v1/attachments/{uploadId}/download"})
    String authorized() {
      return "ok";
    }
  }
}
