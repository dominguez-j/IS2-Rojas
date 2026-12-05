package com.discordia.server.adapter.in.web.controller.ownership;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.OwnershipTransferController;
import com.discordia.server.adapter.in.web.mapper.OwnershipTransferResponseMapperImpl;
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
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.domain.exception.ownership.InvalidOwnershipTransferTargetException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAccessDeniedException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAlreadyPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotFoundException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.OwnershipTransfer;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OwnershipTransferController.class)
@Import(OwnershipTransferResponseMapperImpl.class)
class OwnershipTransferControllerTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID TRANSFER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final Instant NOW = Instant.parse("2026-10-01T10:00:00Z");
  private static final Principal OWNER = () -> "owner";
  private static final Principal RECIPIENT = () -> "juan";
  private static final String SERVER_URL = "/api/v1/servers/" + SERVER_ID + "/ownership-transfers";
  private static final String TRANSFER_URL = "/api/v1/servers/ownership-transfers/" + TRANSFER_ID;

  @Autowired private MockMvc mockMvc;

  @MockitoBean private RequestOwnershipTransferUseCase requestTransfer;
  @MockitoBean private AcceptOwnershipTransferUseCase acceptTransfer;
  @MockitoBean private RejectOwnershipTransferUseCase rejectTransfer;
  @MockitoBean private ListServerOwnershipTransfersUseCase listServerTransfers;
  @MockitoBean private ListReceivedOwnershipTransfersUseCase listReceivedTransfers;

  private OwnershipTransferDetail pending() {
    return new OwnershipTransferDetail(
        OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, "owner", "juan", NOW), "Devs Club");
  }

  @Test
  void requestReturns201WithThePendingTransfer() throws Exception {
    when(requestTransfer.execute(new RequestOwnershipTransferCommand(SERVER_ID, "owner", "juan")))
        .thenReturn(pending());

    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(OWNER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"juan\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.transferId").value(TRANSFER_ID.toString()))
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.serverName").value("Devs Club"))
        .andExpect(jsonPath("$.fromUsername").value("owner"))
        .andExpect(jsonPath("$.toUsername").value("juan"))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.respondedAt").doesNotExist());
  }

  @Test
  void requestWithoutTargetReturns422() throws Exception {
    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(OWNER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\" \"}"))
        .andExpect(status().isUnprocessableContent());
    verifyNoInteractions(requestTransfer);
  }

  @Test
  void requestToNonMemberReturns422() throws Exception {
    when(requestTransfer.execute(any()))
        .thenThrow(new OwnershipTransferTargetNotMemberException("not a member"));

    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(OWNER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"extrano\"}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.detail").value("not a member"));
  }

  @Test
  void requestToSelfReturns422() throws Exception {
    when(requestTransfer.execute(any()))
        .thenThrow(new InvalidOwnershipTransferTargetException("self"));

    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(OWNER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"owner\"}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void requestByNonOwnerReturns403() throws Exception {
    when(requestTransfer.execute(any())).thenThrow(new ServerAccessDeniedException("not owner"));

    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(RECIPIENT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"pedro\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void requestWhileAnotherIsPendingReturns409() throws Exception {
    when(requestTransfer.execute(any()))
        .thenThrow(new OwnershipTransferAlreadyPendingException("pending"));

    mockMvc
        .perform(
            post(SERVER_URL)
                .principal(OWNER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUsername\":\"juan\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void ownerListsThePendingTransferOfTheServer() throws Exception {
    when(listServerTransfers.execute(new ListServerOwnershipTransfersCommand(SERVER_ID, "owner")))
        .thenReturn(List.of(pending()));

    mockMvc
        .perform(get(SERVER_URL).principal(OWNER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].toUsername").value("juan"));
  }

  @Test
  void recipientListsReceivedTransfers() throws Exception {
    when(listReceivedTransfers.execute(new ListReceivedOwnershipTransfersCommand("juan")))
        .thenReturn(List.of(pending()));

    mockMvc
        .perform(get("/api/v1/servers/users/me/ownership-transfers").principal(RECIPIENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].serverName").value("Devs Club"))
        .andExpect(jsonPath("$[0].fromUsername").value("owner"));
    verifyNoInteractions(listServerTransfers);
  }

  @Test
  void acceptReturns200WithAcceptedTransfer() throws Exception {
    OwnershipTransferDetail accepted =
        new OwnershipTransferDetail(pending().transfer().accept("juan", NOW), "Devs Club");
    when(acceptTransfer.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "juan")))
        .thenReturn(accepted);

    mockMvc
        .perform(post(TRANSFER_URL + "/accept").principal(RECIPIENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACCEPTED"))
        .andExpect(jsonPath("$.respondedAt").exists());
  }

  @Test
  void rejectReturns200WithRejectedTransfer() throws Exception {
    OwnershipTransferDetail rejected =
        new OwnershipTransferDetail(pending().transfer().reject("juan", NOW), "Devs Club");
    when(rejectTransfer.execute(new RejectOwnershipTransferCommand(TRANSFER_ID, "juan")))
        .thenReturn(rejected);

    mockMvc
        .perform(post(TRANSFER_URL + "/reject").principal(RECIPIENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));
  }

  @Test
  void respondingByAnotherUserReturns403() throws Exception {
    when(acceptTransfer.execute(any()))
        .thenThrow(new OwnershipTransferAccessDeniedException("not recipient"));

    mockMvc
        .perform(post(TRANSFER_URL + "/accept").principal(OWNER))
        .andExpect(status().isForbidden());
  }

  @Test
  void respondingToMissingTransferReturns404() throws Exception {
    when(rejectTransfer.execute(any()))
        .thenThrow(new OwnershipTransferNotFoundException("missing"));

    mockMvc
        .perform(post(TRANSFER_URL + "/reject").principal(RECIPIENT))
        .andExpect(status().isNotFound());
  }

  @Test
  void respondingTwiceReturns409() throws Exception {
    when(acceptTransfer.execute(any()))
        .thenThrow(new OwnershipTransferNotPendingException("already rejected"));

    mockMvc
        .perform(post(TRANSFER_URL + "/accept").principal(RECIPIENT))
        .andExpect(status().isConflict());
  }
}
