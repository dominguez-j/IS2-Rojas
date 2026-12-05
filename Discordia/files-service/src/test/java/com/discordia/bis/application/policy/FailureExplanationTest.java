package com.discordia.bis.application.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.application.exception.PersistenceFailure;
import java.net.ConnectException;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class FailureExplanationTest {
  @Test
  void unknownFailureIncludesApplicationCallSiteWithoutExternalStackOrMessage() {
    var cause = new IllegalStateException("private provider message");
    cause.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement("external.sdk.Client", "request", "private-path", 1)
        });
    var fields = FailureExplanation.describe(new RuntimeException("private wrapper", cause));
    assertThat(fields.get("error.origin").toString())
        .contains(
            "FailureExplanationTest.unknownFailureIncludesApplicationCallSiteWithoutExternalStackOrMessage:");
    assertThat(fields.toString())
        .doesNotContain(
            "private provider", "private wrapper", "private-path", "external.sdk.Client");
  }

  @Test
  void explainsNestedTransportFailureWithoutPrintingMessages() {
    var failure = new CompletionException("private URL", new ConnectException("private hostname"));
    var fields = FailureExplanation.describe(failure);
    assertThat(fields)
        .containsEntry("error.cause.type", "ConnectException")
        .containsEntry("error.cause.chain", "CompletionException -> ConnectException");
    assertThat(fields.get("error.description").toString())
        .contains("Connection to a dependency failed");
    assertThat(fields.toString()).doesNotContain("private");
  }

  @Test
  void explainsSqlStateWithoutLoggingRowsQueriesOrDatabaseUrls() {
    var fields =
        FailureExplanation.describe(
            new PersistenceFailure(new RuntimeException("sensitive-row"), "40P01"));
    assertThat(fields)
        .containsEntry("database_sql_state", "40P01")
        .containsEntry("database_failure", "DEADLOCK");
    assertThat(fields.toString()).doesNotContain("sensitive-row");
    assertThat(new PersistenceFailure(new RuntimeException(), "private SQL message").sqlState())
        .isEmpty();
  }

  @Test
  void causeTraversalTerminatesOnCyclesAndDepthLimit() {
    var first = new RuntimeException("secret-first");
    var second = new RuntimeException("secret-second");
    first.initCause(second);
    second.initCause(first);
    assertThat(FailureExplanation.describe(first).get("error.cause.chain"))
        .isEqualTo("RuntimeException -> RuntimeException");
    RuntimeException chain = new RuntimeException("secret");
    for (int index = 0; index < 20; index++) chain = new RuntimeException("secret", chain);
    assertThat(FailureExplanation.describe(chain).get("error.cause.chain").toString().split(" -> "))
        .hasSize(10);
  }
}
