package dev.junyoung.omnia.memory.feedback;

import java.time.OffsetDateTime;
import java.util.UUID;

/** submitterType은 USER(관리자 직접 평가) 또는 AGENT(에이전트 보고), source는 MCP 또는 ADMIN이다. */
public record FeedbackView(UUID id, UUID memoryId, int version, UUID taskId, String submitterType, UUID submitterId,
	String source, FeedbackOutcome outcome, String reason, OffsetDateTime createdAt) {
}
