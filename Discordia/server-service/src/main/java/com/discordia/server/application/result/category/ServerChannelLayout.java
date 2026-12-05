package com.discordia.server.application.result.category;

import com.discordia.server.domain.model.Category;
import java.util.List;

public record ServerChannelLayout(
    List<CategoryGroup> categories, List<ChannelWithPermissions> uncategorized) {

  public record CategoryGroup(Category category, List<ChannelWithPermissions> channels) {}
}
