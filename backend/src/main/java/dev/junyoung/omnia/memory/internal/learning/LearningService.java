package dev.junyoung.omnia.memory.internal.learning;

import org.springframework.stereotype.Service;

import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.memory.learning.LearningReport;
import dev.junyoung.omnia.memory.learning.MemoryLearning;

@Service
class LearningService implements MemoryLearning {

	// 메모리 스키마 재구성으로 기존 학습 저장소가 사라졌다. 모델을 부르지 않고 경험도 건드리지 않는다.
	@Override
	public LearningReport analyze(LearningModel model) {
		return LearningReport.EMPTY;
	}
}
