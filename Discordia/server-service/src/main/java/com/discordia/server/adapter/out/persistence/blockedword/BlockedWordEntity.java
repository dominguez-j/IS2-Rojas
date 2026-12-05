package com.discordia.server.adapter.out.persistence.blockedword;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Palabra prohibida de un servidor. La palabra viaja normalizada (minúsculas y sin bordes). */
@Entity
@Table(name = "server_blocked_words")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BlockedWordEntity {

  @EmbeddedId private BlockedWordId id;
}
