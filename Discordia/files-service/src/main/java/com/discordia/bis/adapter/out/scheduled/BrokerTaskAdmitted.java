package com.discordia.bis.adapter.out.scheduled;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import java.util.UUID;

/** Señal local emitida en la transacción que admite una tarea. */
public record BrokerTaskAdmitted(BrokerTaskFlow flow, UUID taskId) implements TaskAdmissionEvent {}
