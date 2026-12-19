package dev.junyoung.omnia.mcp.internal.memory;

import java.util.UUID;

import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;

/** memory_feedback 도구의 출력. duplicate가 true면 이미 기록된 재전송이고 id와 outcome은 먼저 기록된 것이다. */
public record MemoryFeedbackResult(UUID id, UUID memoryId, int version, String outcome, boolean duplicate,
	boolean lateVersion) {

	static MemoryFeedbackResult from(FeedbackReceipt receipt) {
		return new MemoryFeedbackResult(receipt.id(), receipt.memoryId(), receipt.version(), receipt.outcome().name(),
			receipt.duplicate(), receipt.lateVersion());
	}
}
