package dev.junyoung.omnia.curation.internal.service;

import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.internal.executor.LearningExecutor;
import dev.junyoung.omnia.memory.learning.MemoryLearning;
import dev.junyoung.omnia.memory.learning.LearningReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 큐레이션 실행 끝에 경험 학습 분석을 돌린다. 새 경험이 없으면 모델을 만들지도 부르지도 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class LearningStep {

	private final MemoryLearning learning;
	private final LearningExecutor executor;

	/** 모델 호출이 실패하면 예외를 던진다. */
	public LearningReport run(UUID llmModelId, Duration timeout) {
		var report = learning.analyze(input -> executor.open(llmModelId, timeout).decide(input));
		if (report.examined() > 0)
			log.info("메모리 학습 분석: {}", report);
		return report;
	}
}
