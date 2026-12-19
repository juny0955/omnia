package dev.junyoung.omnia.memory.feedback;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.memory.MemoryAudience;

/** 메모리 적용 결과 피드백. 잘못된 입력·적용 범위 밖·없는 메모리·미래 버전은 IllegalArgumentException이다. */
public interface MemoryFeedback {

	/** 에이전트 보고로 기록한다. audience에 적용되지 않는 메모리는 존재하지 않는 것처럼 거절한다. */
	FeedbackReceipt submitByAgent(UUID agentId, MemoryAudience audience, FeedbackCommand command);

	/** 관리자의 직접 평가로 기록한다. */
	FeedbackReceipt submitByUser(FeedbackCommand command);

	List<FeedbackView> list(UUID memoryId);

	List<FeedbackCount> summary(UUID memoryId);

	/** 현재 버전이 ACTIVE인 메모리 중 부정 피드백이 minCount건 이상인 집계. */
	List<FeedbackSignal> signals(int minCount);
}
