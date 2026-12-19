package dev.junyoung.omnia.memory.feedback;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 활성 메모리의 현재 버전에 쌓인 부정 피드백 집계. 확정 규칙의 유지보수 제안을 만드는 입력이다. */
public record FeedbackSignal(UUID memoryId, int version, FeedbackOutcome outcome, int count, int userCount,
	OffsetDateTime lastAt) {
}
