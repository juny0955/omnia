package dev.junyoung.omnia.memory.learning;

/** 분석 입력을 읽고 구조화된 제안을 돌려주는 모델. 제안은 서버가 검증한 뒤에만 쓴다. */
@FunctionalInterface
public interface LearningModel {

	LearningDecision decide(LearningInput input) throws Exception;
}
