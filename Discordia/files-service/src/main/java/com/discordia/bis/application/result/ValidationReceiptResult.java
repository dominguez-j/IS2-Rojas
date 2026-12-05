package com.discordia.bis.application.result;

import com.discordia.bis.application.model.valueObject.InboxEntry;

/** Recibo existente o candidato aún no insertado. */
public record ValidationReceiptResult(InboxEntry receipt) {}
