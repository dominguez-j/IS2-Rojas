package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import java.util.List;
import java.util.Objects;

public record TaskClaimsResult(List<TaskClaim> claims) {
  public TaskClaimsResult {
    if (claims == null || claims.stream().anyMatch(Objects::isNull))
      throw new InvalidOperationResult();
    claims = List.copyOf(claims);
  }
}
