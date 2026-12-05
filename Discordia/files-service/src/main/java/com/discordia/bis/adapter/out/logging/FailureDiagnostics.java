package com.discordia.bis.adapter.out.logging;

import com.discordia.bis.adapter.exception.*;
import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.policy.FailureExplanation;
import com.google.api.gax.rpc.ApiException;
import com.google.cloud.storage.StorageException;
import io.grpc.StatusRuntimeException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Diagnóstico de causas conocidas mediante textos fijos; nunca copia mensajes externos. */
public final class FailureDiagnostics {
  private static final Set<String> STORAGE_REASONS =
      Set.of(
          "invalid",
          "badRequest",
          "required",
          "forbidden",
          "accessDenied",
          "notFound",
          "conditionNotMet",
          "rateLimitExceeded",
          "userRateLimitExceeded",
          "backendError",
          "internalError",
          "authError",
          "invalidArgument",
          "retentionPolicyNotMet",
          "objectUnderActiveHold",
          "billingNotEnabled",
          "userProjectMissing");

  private FailureDiagnostics() {}

  public static Map<String, Object> describe(Throwable failure) {
    var basic = FailureExplanation.describe(failure);
    var fields = new LinkedHashMap<>(basic);
    var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
    Throwable current = failure;
    for (int depth = 0;
        current != null && depth < 10 && seen.add(current);
        depth++, current = current.getCause()) {
      switch (current) {
        case GcsDeletionFailure gcs -> {
          fields.put("storage_operation", gcs.getOperation());
          fields.put("provider_status_code", gcs.getStatusCode());
          fields.putAll(gcs.getDiagnostics());
        }
        case StorageException storage -> fields.putAll(describe(storage));
        case ApiException api -> {
          fields.put("provider_rpc_code", api.getStatusCode().getCode().name());
          fields.put("provider_retryable", api.isRetryable());
          fields.put(
              "error.description",
              "Google API RPC failed; inspect the RPC code, permissions, quota and dependency availability");
        }
        case StatusRuntimeException rpc -> {
          fields.put("provider_rpc_code", rpc.getStatus().getCode().name());
          fields.put(
              "error.description",
              "gRPC request failed; inspect the RPC status code and dependency connectivity");
        }
        case PublicationNotConfirmed publication -> {
          fields.put("broker_failure", publication.getDiagnosticCode());
          fields.put(
              "error.description",
              switch (publication.getDiagnosticCode()) {
                case "BROKER_NACK" ->
                    "The broker negatively acknowledged the publication; acceptance was not confirmed";
                case "UNROUTABLE" ->
                    "The broker returned the mandatory publication; check exchange bindings and routing key";
                case "CONFIRMATION_TIMEOUT" ->
                    "Publisher confirmation timed out; the event may have reached the broker and retries may duplicate it";
                case "INTERRUPTED" ->
                    "Publisher confirmation was interrupted; acceptance remains uncertain";
                default ->
                    "Broker publication could not be confirmed; inspect connection and confirmation cause types";
              });
        }
        case ThumbnailProviderFailure thumbnail -> {
          fields.put("thumbnail_provider_failure", thumbnail.getDiagnosticCode());
          fields.put("provider_status_code", thumbnail.getStatusCode());
          fields.put(
              "error.description",
              switch (thumbnail.getDiagnosticCode()) {
                case "HTTP_STATUS" ->
                    "ImageKit returned a non-success HTTP status; inspect authentication, source access, transformation support or provider availability";
                case "READ_TIMEOUT" -> "The thumbnail response body exceeded its read deadline";
                case "INTERRUPTED" -> "The thumbnail request was interrupted";
                default -> "The thumbnail provider request failed; inspect transport cause types";
              });
        }
        case ThumbnailRejected rejected ->
            fields.put(
                "event.reason",
                Set.of("INVALID_OUTPUT", "INVALID_OUTPUT_DIMENSIONS", "OUTPUT_TOO_LARGE")
                        .contains(String.valueOf(rejected.getReason()))
                    ? rejected.getReason()
                    : "UNRECOGNIZED_REJECTION");
        case DeletionProvenanceMismatch ignored ->
            fields.put(
                "error.description",
                "Object ownership or a permanent deletion marker could not be verified; no completion is confirmed");
        case DestinationProvenanceMismatch ignored ->
            fields.put(
                "error.description",
                "The destination metadata, generation, size or content type differs from the validated source");
        case SourceGenerationUnavailable ignored ->
            fields.put(
                "error.description",
                "The exact source generation or its size is unavailable in GCS");
        case SourceBucketDenied ignored ->
            fields.put(
                "error.description",
                "The source bucket does not match the configured pending bucket");
        case InvalidPromotion ignored ->
            fields.put(
                "error.description",
                "Promotion requires content approval and the configured destination bucket");
        case IncompleteImageDownload ignored ->
            fields.put(
                "error.description",
                "The exact source generation download did not return the expected byte count");
        case ImageReaderUnavailable ignored ->
            fields.put(
                "error.description",
                "No image reader is available for the detected format; check installed providers");
        case MalformedGcsEvent ignored ->
            fields.put(
                "error.description",
                "GCS notification fields, object identity or format violate the expected contract");
        default -> {
          /* Descripción del núcleo y tipos de causas, sin mensajes externos. */
        }
      }
    }
    fields.put("error.cause.type", basic.get("error.cause.type"));
    return Map.copyOf(fields);
  }

  public static Map<String, Object> describe(StorageException failure) {
    var fields = new LinkedHashMap<String, Object>();
    fields.put("provider_status_code", failure.getCode());
    fields.put(
        "provider_reason",
        STORAGE_REASONS.contains(String.valueOf(failure.getReason()))
            ? failure.getReason()
            : "UNAVAILABLE_OR_UNRECOGNIZED");
    fields.put("provider_retryable", failure.isRetryable());
    String message = String.valueOf(failure.getMessage());
    String detail =
        switch (failure.getCode()) {
          case 400 ->
              "GCS rejected the request arguments; check the persisted bucket name and request options";
          case 401 -> "GCS authentication failed; check the worker credentials";
          case 403 -> "GCS denied access; check object permissions, IAM conditions and billing";
          case 404 -> "The requested bucket, object or generation is absent";
          case 409 -> "GCS reported a conflict; check retention and object state";
          case 412 ->
              "A generation or absence precondition failed; another write may have won the race";
          case 429 -> "GCS throttled the request; check quota and request rate";
          case 500, 502, 503, 504 -> "GCS reported a temporary service failure";
          case 0 ->
              "The GCS SDK reported no HTTP status; inspect the cause type for transport failures";
          default -> "GCS operation failed; inspect the HTTP status and provider reason";
        };
    if (message.contains("Invalid bucket name") || message.contains("invalid bucket name")) {
      detail =
          "GCS rejected an invalid bucket name; use a bare name without URI, path or whitespace";
    } else if (message.contains("uniform bucket-level access")) {
      detail = "GCS rejected a legacy ACL operation on a bucket with uniform access";
    } else if (message.contains("generation") && message.contains("required")) {
      detail = "GCS requires an explicit object generation for this request";
    }
    fields.put("error.description", detail);
    if (failure.getCause() != null)
      fields.put("error.cause.type", failure.getCause().getClass().getSimpleName());
    return Map.copyOf(fields);
  }

  public static String bucketFormat(String bucket) {
    if (bucket == null || bucket.isEmpty()) return "EMPTY";
    if (bucket.codePoints().anyMatch(Character::isWhitespace)) return "CONTAINS_WHITESPACE";
    if (bucket.contains("://")) return "URI_INSTEAD_OF_NAME";
    if (bucket.contains("/")) return "PATH_INSTEAD_OF_NAME";
    if (!bucket.matches("[a-z0-9][a-z0-9._-]{1,220}[a-z0-9]")) return "INVALID_NAME_SHAPE";
    return "BARE_NAME";
  }
}
