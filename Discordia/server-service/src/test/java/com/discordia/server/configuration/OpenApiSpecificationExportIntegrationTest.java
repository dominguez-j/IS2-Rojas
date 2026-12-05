package com.discordia.server.configuration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiSpecificationExportIntegrationTest {
  @Autowired private MockMvc mockMvc;

  private static final JsonMapper MAPPER =
      JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
          .build();

  @Test
  void exportsOpenApiSpecification() throws Exception {
    MvcResult result =
        mockMvc.perform(get("/v3/api-docs/v1")).andExpect(status().isOk()).andReturn();
    Object specification =
        MAPPER.readValue(
            result.getResponse().getContentAsString(StandardCharsets.UTF_8), Object.class);
    Path output = Path.of(System.getProperty("openapi.output", "target/openapi.json"));
    if (output.getParent() != null) {
      Files.createDirectories(output.getParent());
    }
    Files.writeString(output, MAPPER.writeValueAsString(specification) + "\n");
  }
}
