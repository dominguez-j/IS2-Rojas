package com.discordia.server.application.port.in.ownership;

import com.discordia.server.application.command.ownership.ListServerOwnershipTransfersCommand;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import java.util.List;

public interface ListServerOwnershipTransfersUseCase {
  List<OwnershipTransferDetail> execute(ListServerOwnershipTransfersCommand command);
}
