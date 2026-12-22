package dev.junyoung.omnia.memory.learning;

/** 쌓인 경험에서 승인 대기 메모리 제안을 만드는 학습 분석. */
public interface MemoryLearning {

	LearningReport analyze(LearningModel model);
}
