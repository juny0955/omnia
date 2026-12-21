package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

/**
 * 기억 변경 제안. memoryId는 CREATE가 승인되기 전에는 null이다.
 */
public record ProposalView(UUID id, UUID memoryId, String title, String content, String scope, String scopeKey, String status,
	int version, String reason, String before, String action, List<ExperienceView> evidence) {
}
