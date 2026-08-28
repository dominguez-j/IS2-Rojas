package com.fiuba.chat.message.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SendOrEditMessageEvent(
        Long id,
        @NotNull(message = "AuthorId must not be null") Long authorId,
        @NotBlank(message = "Content must not be empty")
                @Size(max = 2000, message = "Content must not exceed 2000 characters")
                String content) {}
