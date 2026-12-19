package dev.junyoung.omnia.memory.learning;

import java.util.List;
import java.util.UUID;

/**
 * 쌓인 경험에서 메모리 후보를 만드는 학습 분석. 후보(CANDIDATE)만 만들고 확정 규칙은 바꾸지 않는다.
 * 새 경험이 없으면 모델을 부르지 않는다.
 */
public interface MemoryLearning {

	/** 모델 호출이 실패하면 IllegalStateException이다. 이미 처리한 경험은 다시 세지 않으므로 재시도해도 안전하다. */
	LearningReport analyze(LearningModel model);

	/** 검토 대기 중인 충돌·예외·근거 추가 신호. */
	List<LearningFinding> findings();

	/** 검토를 마친 신호를 닫는다. 이미 닫았으면 아무 일도 없다. 없는 id는 IllegalArgumentException이다. */
	void dismiss(UUID findingId);

	/** 메모리에 연결된 경험과 그 근거가 명시적 선호인지 에이전트 추론인지. */
	List<LearningTrace> traces(UUID memoryId);
}
