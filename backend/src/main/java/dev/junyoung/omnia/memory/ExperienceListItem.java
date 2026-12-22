package dev.junyoung.omnia.memory;

import java.util.UUID;

/** 관리자 경험 목록 항목. */
public record ExperienceListItem(UUID id, String type, String context, String observation, String feedback,
		UUID projectId, UUID taskId, UUID agentId, String status, String reason) {
}
