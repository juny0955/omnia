package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.ProposalDetail;
import dev.junyoung.omnia.memory.ProposalEvent;
import dev.junyoung.omnia.memory.ProposalView;
import dev.junyoung.omnia.memory.SourceRef;

public record ProposalDetailResponse(UUID id, UUID memoryId, String title, String content, String scope, String scopeKey,
	String status, int version, String reason, String before, String action, List<ExperienceView> evidence,
	List<MemoryDraft> outputs, List<SourceRef> sources, List<ProposalEvent> history,
	String beforeScope, String beforeScopeKey) {

	public static ProposalDetailResponse from(ProposalDetail d) {
		ProposalView v = d.proposal();
		return new ProposalDetailResponse(v.id(), v.memoryId(), v.title(), v.content(), v.scope(), v.scopeKey(), v.status(),
			v.version(), v.reason(), v.before(), v.action(), v.evidence(), d.outputs(), d.sources(), d.history(),
			d.beforeScope(), d.beforeScopeKey());
	}
}
