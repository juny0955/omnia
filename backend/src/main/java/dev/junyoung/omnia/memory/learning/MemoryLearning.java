package dev.junyoung.omnia.memory.learning;

/** 쌓인 경험에서 메모리 제안을 만드는 학습 분석. 새 학습 모델이 들어오기 전까지는 아무것도 하지 않는다. */
public interface MemoryLearning {

	LearningReport analyze(LearningModel model);
}
