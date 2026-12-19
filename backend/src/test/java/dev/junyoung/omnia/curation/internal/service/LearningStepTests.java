package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.internal.executor.LearningExecutor;
import dev.junyoung.omnia.memory.learning.LearningReport;
import dev.junyoung.omnia.memory.learning.MemoryLearning;

@DisplayName("메모리 학습 단계")
class LearningStepTests {

	MemoryLearning learning = mock(MemoryLearning.class);
	LearningExecutor executor = mock(LearningExecutor.class);
	LearningStep step = new LearningStep(learning, executor);

	@Test
	@DisplayName("분석할 새 경험이 없으면 모델을 열지 않는다")
	void doesNotOpenModelWithoutInput() {
		when(learning.analyze(any())).thenReturn(new LearningReport(2, 2, 0, 0, 0, 0, 0));

		assertThat(step.run(UUID.randomUUID(), Duration.ofSeconds(5))).isEqualTo(new LearningReport(2, 2, 0, 0, 0, 0, 0));
		verifyNoInteractions(executor);
	}

	@Test
	@DisplayName("새 경험 분석 결과를 돌려준다")
	void reportsAnalysis() {
		when(learning.analyze(any())).thenReturn(new LearningReport(3, 1, 1, 0, 0, 0, 1));

		assertThat(step.run(UUID.randomUUID(), Duration.ofSeconds(5))).isEqualTo(new LearningReport(3, 1, 1, 0, 0, 0, 1));
	}
}
