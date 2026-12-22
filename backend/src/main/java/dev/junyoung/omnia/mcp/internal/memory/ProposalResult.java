package dev.junyoung.omnia.mcp.internal.memory;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.ProposalEvent;

/** 에이전트에게 보이는 메모리 제안. memoryId는 CREATE 승인 전에는 null이고 baseVersion은 대상 규칙의 기준 버전이다. history는 get에서만 채운다. evidence는 호출자의 프로젝트에 속한 경험만 담는다. */
public record ProposalResult(UUID id, UUID memoryId, Integer baseVersion, String title, String content, String scope, String scopeKey, String status,
	int version, String action, String reason, String before, List<ExperienceView> evidence, List<ProposalEvent> history, String reviewUrl) {
}
