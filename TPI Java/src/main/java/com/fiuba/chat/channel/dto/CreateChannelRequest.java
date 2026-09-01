package com.fiuba.chat.channel.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
public class CreateChannelRequest {

    @NotBlank(message = "Channel name cannot be empty")
    @Size(min = 1, max = 100, message = "Channel name length must be between 1 and 100")
    @Pattern(regexp = "^[^\\u0000]*$", message = "Channel name contains invalid characters")
    private String name;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public CreateChannelRequest(@JsonProperty("name") String name) {
        this.name = name;
    }
}
