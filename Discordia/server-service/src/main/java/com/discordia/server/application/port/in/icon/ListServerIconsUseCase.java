package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.result.icon.ServerIconView;
import java.util.List;

public interface ListServerIconsUseCase {
  List<ServerIconView> execute(String requesterUsername);
}
