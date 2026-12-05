package com.discordia.bis.adapter.out.scheduled.deletion;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskDispatchTrigger;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;

public final class EmojiDeletionDispatchTrigger extends BrokerTaskDispatchTrigger {
  public EmojiDeletionDispatchTrigger(ImageDeletionAdapterService service) {
    super(
        BrokerTaskFlow.EMOJI_DELETE,
        service::wakeEmojiDeletion,
        service.startEmojiDeletionRecovery());
  }
}
