package com.fiuba.chat.channel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateChannelRequest {

    @NotBlank(message = "The channel name cannot be empty")
    @Size(min = 1, max = 50, message = "The channel name must be between 1 and 50 characters")
    private String name;
}
