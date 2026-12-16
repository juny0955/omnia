package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;

import dev.junyoung.omnia.curation.administration.InstructionView;

public record InstructionResponse(String domain, Integer version, String body, boolean usesDefault,
	OffsetDateTime createdAt) {

	public static InstructionResponse from(InstructionView v) {
		return new InstructionResponse(v.domain().name(), v.version(), v.body(), v.usesDefault(), v.createdAt());
	}
}
