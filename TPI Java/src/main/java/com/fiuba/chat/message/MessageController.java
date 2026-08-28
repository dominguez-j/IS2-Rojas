package com.fiuba.chat.message;

import com.fiuba.chat.common.dto.ApiResponse;
import com.fiuba.chat.message.dto.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/channels/{channelId}/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<MessageResponse>>> getMessages(
            @PathVariable Long channelId) {

        List<MessageResponse> response = messageService.getMessagesByChannelId(channelId);
        return ResponseEntity.ok(new ApiResponse<>(response));
    }
}
