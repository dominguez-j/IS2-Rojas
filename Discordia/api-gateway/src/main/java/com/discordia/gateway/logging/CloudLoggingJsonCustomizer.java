package com.discordia.gateway.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/** Keep ECS log.level and expose Cloud Logging's severity at the root. */
public final class CloudLoggingJsonCustomizer
    implements StructuredLoggingJsonMembersCustomizer<ILoggingEvent> {
  @Override
  public void customize(JsonWriter.Members<ILoggingEvent> members) {
    members.add(
        "severity",
        event ->
            switch (event.getLevel().toInt()) {
              case Level.WARN_INT -> "WARNING";
              case Level.TRACE_INT -> "DEBUG";
              default -> event.getLevel().toString();
            });
  }
}
