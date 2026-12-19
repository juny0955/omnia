package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

/**
 * 검토 대기 제안. 일반 후보(action CREATE)는 id·version이 기억의 것이고, 유지보수 제안은 제안의 것이다.
 * 산출물이 여러 개면 title·content는 요약이며 전체는 {@link ProposalDetail#outputs()}에 있다.
 */
public record ProposalView(UUID id, String title, String content, String scope, String scopeKey, String status,
	int version, String reason, String before, String action, List<ExperienceView> evidence) {
}
