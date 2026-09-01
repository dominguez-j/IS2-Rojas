package com.fiuba.chat.message;

import com.fiuba.chat.common.dto.ApiResponse;
import com.fiuba.chat.message.dto.*;
import com.fiuba.chat.message.exception.InvalidChannelIdException;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/channels/{channelId}/messages")
@RequiredArgsConstructor
public class MessageController {

    private static final Pattern DECIMAL_ID_PATTERN = Pattern.compile("\\d+");

    private final MessageService messageService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<MessageResponse>>> getMessages(
            @PathVariable String channelId) {

        if (!channelId.matches("^[1-9][0-9]{0,18}$")) {
            throw new InvalidChannelIdException("Invalid channel id: " + channelId);
        }

        Long parsedChannelId = parseChannelId(channelId);
        List<MessageResponse> response = messageService.getMessagesByChannelId(parsedChannelId);
        return ResponseEntity.ok(new ApiResponse<>(response));
    }

    private Long parseChannelId(String rawChannelId) {
        if (rawChannelId == null || !DECIMAL_ID_PATTERN.matcher(rawChannelId).matches()) {
            throw new InvalidChannelIdException(rawChannelId);
        }
        try {
            return Long.parseLong(rawChannelId);
        } catch (NumberFormatException e) {
            throw new InvalidChannelIdException(rawChannelId);
        }
    }
}
