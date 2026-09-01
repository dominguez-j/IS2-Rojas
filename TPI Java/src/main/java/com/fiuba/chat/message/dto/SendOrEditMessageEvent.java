package com.fiuba.chat.message.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SendOrEditMessageEvent {

    @Positive(message = "Id must be positive")
    private Long id;

    @NotNull(message = "AuthorId must not be null")
    @Positive(message = "AuthorId must be positive")
    @Max(value = Integer.MAX_VALUE, message = "AuthorId exceeds valid range")
    private Long authorId;

    @NotBlank(message = "Content must not be empty")
    @Size(max = 2000, message = "Content must not exceed 2000 characters")
    @Pattern(regexp = "^[^\\u0000]*$", message = "Content must not contain null characters")
    private String content;

    public SendOrEditMessageEvent(Long authorId, String content) {
        this.id = null;
        this.authorId = authorId;
        this.content = content;
    }
}
