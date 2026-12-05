package com.discordia.voice.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "IncomingCallsResponse", description = "Llamadas entrantes que todavía suenan.")
public record IncomingCallsResponse(List<CallResponse> items) {}
