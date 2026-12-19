package dev.junyoung.omnia.mcp.internal.memory;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.memory.ExperienceView;

/** 에이전트에게 보이는 메모리 제안. evidence는 호출자의 프로젝트에 속한 경험만 담는다. */
public record ProposalResult(UUID id, String title, String content, String scope, String scopeKey, String status,
	int version, String action, String reason, String before, List<ExperienceView> evidence, String reviewUrl) {
}
