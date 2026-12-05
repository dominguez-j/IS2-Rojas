package com.discordia.voice.health;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Probes de Cloud Run. El servicio no guarda estado propio: si responde, está listo. */
@RestController
class HealthController {

  @GetMapping("/livez")
  ResponseEntity<Void> livez() {
    return ResponseEntity.ok().build();
  }

  @GetMapping("/readyz")
  ResponseEntity<Void> readyz() {
    return ResponseEntity.ok().build();
  }
}
