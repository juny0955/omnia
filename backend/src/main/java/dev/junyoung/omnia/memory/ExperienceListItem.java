package dev.junyoung.omnia.memory;

import java.util.UUID;

/** 관리자 경험 목록 항목. processed는 분석에서 결론이 났거나 중복이거나 근거로 연결된 경험이다. */
public record ExperienceListItem(UUID id, String type, String context, String observation, String feedback,
		UUID projectId, UUID taskId, UUID agentId, boolean processed) {
}
