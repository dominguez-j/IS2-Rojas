package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.ownership.CreateOwnershipTransferRequest;
import com.discordia.server.adapter.in.web.dto.ownership.OwnershipTransferResponse;
import com.discordia.server.adapter.in.web.mapper.OwnershipTransferResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.command.ownership.AcceptOwnershipTransferCommand;
import com.discordia.server.application.command.ownership.ListReceivedOwnershipTransfersCommand;
import com.discordia.server.application.command.ownership.ListServerOwnershipTransfersCommand;
import com.discordia.server.application.command.ownership.RejectOwnershipTransferCommand;
import com.discordia.server.application.command.ownership.RequestOwnershipTransferCommand;
import com.discordia.server.application.port.in.ownership.AcceptOwnershipTransferUseCase;
import com.discordia.server.application.port.in.ownership.ListReceivedOwnershipTransfersUseCase;
import com.discordia.server.application.port.in.ownership.ListServerOwnershipTransfersUseCase;
import com.discordia.server.application.port.in.ownership.RejectOwnershipTransferUseCase;
import com.discordia.server.application.port.in.ownership.RequestOwnershipTransferUseCase;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(
    name = "Ownership Transfers",
    description = "Transferir la propiedad de un servidor a otro miembro")
public class OwnershipTransferController {
  private final RequestOwnershipTransferUseCase requestTransfer;
  private final AcceptOwnershipTransferUseCase acceptTransfer;
  private final RejectOwnershipTransferUseCase rejectTransfer;
  private final ListServerOwnershipTransfersUseCase listServerTransfers;
  private final ListReceivedOwnershipTransfersUseCase listReceivedTransfers;
  private final OwnershipTransferResponseMapper mapper;

  @PostMapping("/{serverId}/ownership-transfers")
  @BearerOperation(
      summary = "Iniciar una transferencia de propiedad",
      description =
          "Crea una solicitud pendiente para ceder el servidor a otro miembro. La propiedad no"
              + " cambia hasta que el destinatario acepta. Solo el propietario puede hacerlo.")
  @ApiResponse(
      responseCode = "201",
      description = "Transferencia pendiente creada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = OwnershipTransferResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede transferir el servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(
      code = "409",
      description = "El servidor ya tiene una transferencia de propiedad pendiente")
  @ProblemResponse(
      code = "422",
      description = "El destinatario no es miembro del servidor, es el propio dueño o es inválido")
  public ResponseEntity<OwnershipTransferResponse> requestTransfer(
      @PathVariable UUID serverId,
      @Valid @RequestBody CreateOwnershipTransferRequest request,
      Principal principal) {
    OwnershipTransferResponse response =
        mapper.toResponse(
            requestTransfer.execute(
                new RequestOwnershipTransferCommand(
                    serverId, principal.getName(), request.targetUsername())));
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/{serverId}/ownership-transfers")
  @BearerOperation(
      summary = "Ver la transferencia pendiente de un servidor",
      description =
          "Devuelve la transferencia pendiente del servidor, o una lista vacía si no hay. Solo el"
              + " propietario puede consultarla.")
  @ApiResponse(
      responseCode = "200",
      description = "Transferencias pendientes del servidor (a lo sumo una)",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(schema = @Schema(implementation = OwnershipTransferResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede consultarla")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<OwnershipTransferResponse>> listServerTransfers(
      @PathVariable UUID serverId, Principal principal) {
    return ResponseEntity.ok(
        listServerTransfers
            .execute(new ListServerOwnershipTransfersCommand(serverId, principal.getName()))
            .stream()
            .map(mapper::toResponse)
            .toList());
  }

  @GetMapping("/users/me/ownership-transfers")
  @BearerOperation(
      summary = "Listar transferencias de propiedad recibidas",
      description =
          "Devuelve las transferencias pendientes en las que el usuario autenticado es el"
              + " destinatario.")
  @ApiResponse(
      responseCode = "200",
      description = "Transferencias pendientes recibidas",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(schema = @Schema(implementation = OwnershipTransferResponse.class))))
  @UnauthorizedResponse
  public ResponseEntity<List<OwnershipTransferResponse>> listReceivedTransfers(
      Principal principal) {
    return ResponseEntity.ok(
        listReceivedTransfers
            .execute(new ListReceivedOwnershipTransfersCommand(principal.getName()))
            .stream()
            .map(mapper::toResponse)
            .toList());
  }

  @PostMapping("/ownership-transfers/{transferId}/accept")
  @BearerOperation(
      summary = "Aceptar una transferencia de propiedad",
      description =
          "El destinatario pasa a ser el propietario y el anterior queda como miembro. Solo el"
              + " destinatario puede aceptarla.")
  @ApiResponse(
      responseCode = "200",
      description = "Transferencia aceptada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = OwnershipTransferResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no es el destinatario")
  @ProblemResponse(code = "404", description = "No existe la transferencia o su servidor")
  @ProblemResponse(code = "409", description = "La transferencia ya fue respondida")
  @ProblemResponse(
      code = "422",
      description = "El destinatario ya no es miembro del servidor o el id es inválido")
  public ResponseEntity<OwnershipTransferResponse> acceptTransfer(
      @PathVariable UUID transferId, Principal principal) {
    return ResponseEntity.ok(
        mapper.toResponse(
            acceptTransfer.execute(
                new AcceptOwnershipTransferCommand(transferId, principal.getName()))));
  }

  @PostMapping("/ownership-transfers/{transferId}/reject")
  @BearerOperation(
      summary = "Rechazar una transferencia de propiedad",
      description = "La propiedad no cambia. Solo el destinatario puede rechazar la transferencia.")
  @ApiResponse(
      responseCode = "200",
      description = "Transferencia rechazada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = OwnershipTransferResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no es el destinatario")
  @ProblemResponse(code = "404", description = "No existe la transferencia o su servidor")
  @ProblemResponse(code = "409", description = "La transferencia ya fue respondida")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<OwnershipTransferResponse> rejectTransfer(
      @PathVariable UUID transferId, Principal principal) {
    return ResponseEntity.ok(
        mapper.toResponse(
            rejectTransfer.execute(
                new RejectOwnershipTransferCommand(transferId, principal.getName()))));
  }
}
