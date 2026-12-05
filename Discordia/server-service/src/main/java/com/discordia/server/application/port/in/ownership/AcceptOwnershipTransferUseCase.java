package com.discordia.server.application.port.in.ownership;

import com.discordia.server.application.command.ownership.AcceptOwnershipTransferCommand;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;

public interface AcceptOwnershipTransferUseCase {
  OwnershipTransferDetail execute(AcceptOwnershipTransferCommand command);
}
