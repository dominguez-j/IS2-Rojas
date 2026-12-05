package com.discordia.server.application.port.in.ownership;

import com.discordia.server.application.command.ownership.ListReceivedOwnershipTransfersCommand;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import java.util.List;

public interface ListReceivedOwnershipTransfersUseCase {
  List<OwnershipTransferDetail> execute(ListReceivedOwnershipTransfersCommand command);
}
