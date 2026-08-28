package com.fiuba.chat.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ErrorResponse {
    @Builder.Default private String type = "about:blank";
    private String title;
    private Integer status;
    private String detail;
    private String instance;
}
