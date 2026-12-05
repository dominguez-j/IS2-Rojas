package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.*;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.SSLException;

/** Explicaciones fijas de fallos del núcleo y Java, sin leer mensajes externos. */
public final class FailureExplanation {
  private FailureExplanation() {}

  public static Map<String, Object> describe(Throwable failure) {
    var fields = new LinkedHashMap<String, Object>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
    var chain = new ArrayList<String>();
    String description = explanation(failure);
    Throwable current = failure;
    while (current != null && chain.size() < 10 && seen.add(current)) {
      chain.add(current.getClass().getSimpleName());
      String known = explanation(current);
      if (known != null) description = known;
      Arrays.stream(current.getStackTrace())
          .limit(50)
          .filter(frame -> frame.getClassName().startsWith("com.discordia.bis."))
          .findFirst()
          .ifPresent(
              frame ->
                  fields.put(
                      "error.origin",
                      frame.getClassName()
                          + "."
                          + frame.getMethodName()
                          + ":"
                          + frame.getLineNumber()));
      if (current instanceof PersistenceFailure persistence) {
        persistence
            .sqlState()
            .ifPresent(
                state -> {
                  fields.put("database_sql_state", state);
                  fields.put("database_failure", sqlExplanation(state));
                });
      }
      if (current instanceof TaskExecutionFailure task) {
        fields.put("task_id", task.getTaskId());
        fields.put("task_kind", task.getTaskKind().name());
      }
      current = current.getCause();
    }
    fields.put(
        "error.description",
        description == null
            ? "Unexpected technical failure; inspect the cause types and the operation identifiers"
            : description);
    fields.put("error.cause.type", chain.getLast());
    fields.put("error.cause.chain", String.join(" -> ", chain));
    return Map.copyOf(fields);
  }

  private static String explanation(Throwable failure) {
    return switch (failure) {
      case PersistenceFailure ignored ->
          "Database transaction could not be confirmed; inspect SQL state and database availability";
      case MessageConflict ignored ->
          "Message identity conflicts with persisted content; the same identity cannot represent another request";
      case TaskIdentityConflict ignored -> "Task identity was reused with different content";
      case MissingOutboxEvent ignored ->
          "The claimed publication has no available outbox event; inspect task and outbox consistency";
      case InvalidDeletionRequest ignored ->
          "Deletion request violates the contract; check version, required fields, UUIDs and UTC timestamp";
      case InvalidValidationRequest ignored ->
          "Validation requires a valid upload, UTC time and transport identity";
      case InvalidValidationEvent ignored ->
          "Validation event violates the expected result contract";
      case InvalidTaskClaim ignored -> "The task claim lacks a valid identity, token or lease";
      case InvalidTaskParameters ignored -> "Task identity, polling capacity or lease is invalid";
      case InvalidPendingEvent ignored ->
          "The publication event is incomplete or exceeds its allowed size";
      case InvalidSourceImage ignored ->
          "Source image size or byte content violates the application contract";
      case InvalidThumbnail ignored -> "Thumbnail source, recipe or state violates its invariants";
      case ThumbnailRejected ignored ->
          "Thumbnail output failed content validation; inspect the fixed rejection reason";
      case RejectedExecutionException ignored ->
          "The local executor rejected dispatch; check shutdown and available capacity";
      case TimeoutException ignored ->
          "The operation exceeded its deadline; check dependency latency and timeout configuration";
      case InterruptedException ignored ->
          "The operation was interrupted; check worker shutdown or cancellation";
      case HttpTimeoutException ignored -> "The HTTP request exceeded its deadline";
      case SocketTimeoutException ignored -> "The network read or connection exceeded its deadline";
      case ConnectException ignored ->
          "Connection to a dependency failed; check network connectivity and service availability";
      case UnknownHostException ignored ->
          "Dependency hostname resolution failed; check DNS and configured endpoints";
      case SSLException ignored ->
          "TLS negotiation or verification failed; check certificates and trust configuration";
      case IOException ignored ->
          "An I/O operation failed; inspect the cause type and dependency availability";
      default -> null;
    };
  }

  private static String sqlExplanation(String state) {
    return switch (state) {
      case "23505" -> "UNIQUE_CONSTRAINT_CONFLICT";
      case "23503" -> "FOREIGN_KEY_CONFLICT";
      case "23502" -> "REQUIRED_COLUMN_MISSING";
      case "23514" -> "CHECK_CONSTRAINT_VIOLATION";
      case "40001" -> "SERIALIZATION_CONFLICT";
      case "40P01" -> "DEADLOCK";
      case "53300" -> "CONNECTION_LIMIT_REACHED";
      case "57014" -> "QUERY_CANCELLED_OR_TIMED_OUT";
      case "55P03" -> "LOCK_UNAVAILABLE";
      case "42P01", "42703" -> "SCHEMA_MISMATCH";
      case "42501" -> "DATABASE_PERMISSION_DENIED";
      default -> state.startsWith("08") ? "CONNECTION_FAILURE" : "DATABASE_OPERATION_FAILED";
    };
  }
}
