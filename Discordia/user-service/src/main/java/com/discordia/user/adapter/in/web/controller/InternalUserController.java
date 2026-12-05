package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.DmPolicyResponse;
import com.discordia.user.adapter.in.web.dto.PresenceStateResponse;
import com.discordia.user.adapter.in.web.dto.UserExistenceResponse;
import com.discordia.user.application.port.in.CheckDmPolicyUseCase;
import com.discordia.user.application.port.in.CheckUserExistsUseCase;
import com.discordia.user.application.port.in.GetPresenceStateUseCase;
import com.discordia.user.application.result.DmPolicy;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints internos de usuarios consumidos por otros microservicios. */
@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class InternalUserController {
  private final CheckUserExistsUseCase checkUserExists;
  private final CheckDmPolicyUseCase checkDmPolicy;
  private final GetPresenceStateUseCase presenceState;

  @GetMapping("/{username}/exists")
  public ResponseEntity<UserExistenceResponse> exists(@PathVariable String username) {
    return ResponseEntity.ok(new UserExistenceResponse(checkUserExists.execute(username)));
  }

  @GetMapping("/dm-policy")
  public ResponseEntity<DmPolicyResponse> dmPolicy(
      @RequestParam String sender, @RequestParam String recipient) {
    DmPolicy policy = checkDmPolicy.execute(new Username(sender), new Username(recipient));
    return ResponseEntity.ok(new DmPolicyResponse(policy.recipientExists(), policy.blocked()));
  }

  /** Estado elegido del perfil; 404 si la cuenta no existe o no está activa. */
  @GetMapping("/{username}/presence-state")
  public ResponseEntity<PresenceStateResponse> presenceState(@PathVariable String username) {
    return presenceState
        .execute(username)
        .map(state -> ResponseEntity.ok(new PresenceStateResponse(state.name())))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }
}
