package dev.junyoung.omnia.memory.feedback;

import java.util.UUID;

/**
 * @param duplicate 이미 기록된 재전송이면 true. 이때 id와 outcome은 먼저 기록된 것이다.
 * @param lateVersion 제출한 버전이 이미 수정되어 현재 버전보다 낮으면 true
 */
public record FeedbackReceipt(UUID id, UUID memoryId, int version, FeedbackOutcome outcome, boolean duplicate,
	boolean lateVersion) {
}
