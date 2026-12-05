package com.discordia.user.contract;

import com.discordia.user.UserApplication;
import org.springframework.boot.SpringApplication;

/** Runs the real HTTP application with a test-only storage signing fixture. */
public final class ContractTestApplication {
  private ContractTestApplication() {}

  public static void main(String[] args) {
    SpringApplication.from(UserApplication::main)
        .with(ContractSigningConfiguration.class)
        .run(args);
  }
}
