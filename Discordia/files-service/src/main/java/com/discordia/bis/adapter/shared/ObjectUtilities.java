package com.discordia.bis.adapter.shared;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public class ObjectUtilities {
  private final EntityManager entityManager;

  public void refresh(Object entity) {
    entityManager.refresh(entity);
  }
}
