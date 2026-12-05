package com.discordia.server.application.port.in.ownership;

import com.discordia.server.application.command.ownership.RejectOwnershipTransferCommand;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;

public interface RejectOwnershipTransferUseCase {
  OwnershipTransferDetail execute(RejectOwnershipTransferCommand command);
}
