package com.discordia.server.health;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {

  private final DataSource dataSource;

  HealthController(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @GetMapping("/livez")
  ResponseEntity<Void> livez() {
    return ResponseEntity.ok().build();
  }

  @GetMapping("/readyz")
  ResponseEntity<Void> readyz() {
    try (var connection = dataSource.getConnection()) {
      if (connection.isValid(2)) {
        return ResponseEntity.ok().build();
      }
    } catch (SQLException ignored) {
      // Dependency unavailable.
    }

    return ResponseEntity.status(503).build();
  }
}
