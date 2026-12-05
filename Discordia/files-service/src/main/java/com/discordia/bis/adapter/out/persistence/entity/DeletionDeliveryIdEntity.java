package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

/** Identidad compuesta: una solicitud numerada de una baja. */
@Embeddable
@Getter
@Setter
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class DeletionDeliveryIdEntity implements Serializable {
  @Column(name = "deletion_id", nullable = false)
  private UUID deletionId;

  @Column(name = "request_no", nullable = false)
  private long requestNo;
}
