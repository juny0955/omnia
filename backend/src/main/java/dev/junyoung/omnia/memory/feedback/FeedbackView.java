package dev.junyoung.omnia.memory.feedback;

import java.time.OffsetDateTime;
import java.util.UUID;

/** source는 기록한 출처이며 에이전트는 AGENT:{agentId}이다. */
public record FeedbackView(UUID id, UUID memoryId, int version, String source, String outcome, String reason,
	OffsetDateTime createdAt, UUID taskId) {
}
