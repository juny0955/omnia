package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

import dev.junyoung.omnia.memory.ProposalView;

public record ProposalResponse(UUID id, UUID memoryId, String title, String content, String scope, String scopeKey, String status,
	int version, String reason, String before, String action) {

	public static ProposalResponse from(ProposalView v) {
		return new ProposalResponse(v.id(), v.memoryId(), v.title(), v.content(), v.scope(), v.scopeKey(), v.status(), v.version(),
			v.reason(), v.before(), v.action());
	}
}
