package com.discordia.server.application.port.in.ownership;

import com.discordia.server.application.command.ownership.RequestOwnershipTransferCommand;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;

public interface RequestOwnershipTransferUseCase {
  OwnershipTransferDetail execute(RequestOwnershipTransferCommand command);
}
