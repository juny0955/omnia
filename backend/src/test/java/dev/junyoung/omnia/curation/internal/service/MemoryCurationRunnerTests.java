package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import dev.junyoung.omnia.curation.internal.repository.MemoryRunRepository;
import dev.junyoung.omnia.curation.internal.repository.MemorySettingRepository;
import dev.junyoung.omnia.memory.learning.LearningReport;

@DisplayName("메모리 큐레이션 실행기")
class MemoryCurationRunnerTests {
	MemorySettingRepository settings = mock(MemorySettingRepository.class);
	MemoryRunRepository runs = mock(MemoryRunRepository.class);
	LearningStep learning = mock(LearningStep.class);
	MemoryMaintenanceStep maintenance = mock(MemoryMaintenanceStep.class);
	ExecutorService executor = mock(ExecutorService.class);
	MemoryCurationRunner runner = new MemoryCurationRunner(settings, runs, learning, maintenance, executor);
	UUID model = UUID.randomUUID();
	UUID id = UUID.randomUUID();
	MemorySettingRepository.Setting setting = new MemorySettingRepository.Setting(true, "0 * * * * *", "UTC", model, 60, null);

	@Test
	@DisplayName("학습 실패 후에도 유지보수를 실행하고 각 결과를 기록한다")
	void recordsFailureAndContinues() throws Exception {
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenThrow(new IllegalStateException("모델 오류"));
		when(maintenance.run(eq(model), any())).thenReturn(new MemoryMaintenanceStep.Result(3, 2));
		runner.execute(id, setting);
		var order = inOrder(learning, runs, maintenance);
		order.verify(learning).run(eq(model), any());
		order.verify(runs).learning(id, "FAILED", null, "모델 오류");
		order.verify(maintenance).run(eq(model), any());
		order.verify(runs).maintenance(id, "SUCCEEDED", "{\"analyzed\":3,\"proposed\":2}", null);
		order.verify(runs).finish(id, "FAILED", "모델 오류");
	}

	@Test
	@DisplayName("학습 보고서의 모델 실패도 단계 실패로 기록한다")
	void recordsLearningReportFailure() throws Exception {
		when(maintenance.run(eq(model), any())).thenReturn(new MemoryMaintenanceStep.Result(0, 0));
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenReturn(new LearningReport(1, 0, 0, 0, 0, 0, 0, 1, "모델 오류"));
		runner.execute(id, setting);
		verify(runs).learning(eq(id), eq("FAILED"), org.mockito.ArgumentMatchers.contains("\"failed\":1"), eq("모델 오류"));
		verify(maintenance).run(eq(model), any());
		verify(runs).finish(id, "FAILED", "모델 오류");
	}

	@Test
	@DisplayName("학습과 유지보수 성공을 순서대로 기록한다")
	void recordsSuccess() throws Exception {
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenReturn(new LearningReport(1, 0, 0, 0, 0, 0, 0));
		when(maintenance.run(eq(model), any())).thenReturn(new MemoryMaintenanceStep.Result(1, 0));
		runner.execute(id, setting);
		var order = inOrder(learning, maintenance, runs);
		order.verify(learning).run(eq(model), any());
		order.verify(runs).learning(eq(id), eq("SUCCEEDED"), any(), eq(null));
		order.verify(maintenance).run(eq(model), any());
		order.verify(runs).finish(id, "SUCCEEDED", null);
	}

	@Test
	@DisplayName("분석 대상이 없으면 단계와 전체를 SKIPPED로 기록한다")
	void skipsWhenNothingToAnalyze() throws Exception {
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenReturn(LearningReport.EMPTY);
		when(maintenance.run(eq(model), any())).thenReturn(new MemoryMaintenanceStep.Result(0, 0));
		runner.execute(id, setting);
		verify(runs).learning(eq(id), eq("SKIPPED"), any(), eq(null));
		verify(runs).maintenance(id, "SKIPPED", "{\"analyzed\":0,\"proposed\":0}", null);
		verify(runs).finish(id, "SKIPPED", null);
	}

	@Test
	@DisplayName("분석했으면 제안이 0이어도 SUCCEEDED이고 한쪽만 건너뛰어도 전체는 SUCCEEDED다")
	void analyzedWithoutProposalSucceeds() throws Exception {
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenReturn(LearningReport.EMPTY);
		when(maintenance.run(eq(model), any())).thenReturn(new MemoryMaintenanceStep.Result(2, 0));
		runner.execute(id, setting);
		verify(runs).learning(eq(id), eq("SKIPPED"), any(), eq(null));
		verify(runs).maintenance(id, "SUCCEEDED", "{\"analyzed\":2,\"proposed\":0}", null);
		verify(runs).finish(id, "SUCCEEDED", null);
	}

	@Test
	@DisplayName("한쪽이 건너뛰어도 다른 쪽 오류가 있으면 전체는 FAILED다")
	void failureBeatsSkip() throws Exception {
		when(runs.learning(any(), any(), any(), any())).thenReturn(true);
		when(learning.run(eq(model), any())).thenReturn(LearningReport.EMPTY);
		when(maintenance.run(eq(model), any())).thenThrow(new IllegalStateException("유지보수 오류"));
		runner.execute(id, setting);
		verify(runs).learning(eq(id), eq("SKIPPED"), any(), eq(null));
		verify(runs).finish(id, "FAILED", "유지보수 오류");
	}

	@Test
	@DisplayName("실행 중이거나 중복 예약이면 수동 실행을 거부한다")
	void refusesDuplicate() {
		when(settings.get()).thenReturn(setting);
		when(runs.start(any(), any(), any(), anyInt())).thenThrow(new DuplicateKeyException("중복"));
		assertThatThrownBy(() -> runner.start(null)).isInstanceOf(IllegalStateException.class).hasMessageContaining("실행 중");
		verify(executor, never()).execute(any());
	}

	@Test
	@DisplayName("만료 정리 후에도 아직 끝나지 않은 실행과 겹치지 않는다")
	void refusesWhileLocalRunStillActive() {
		when(settings.get()).thenReturn(setting);
		when(runs.start(any(), any(), any(), anyInt())).thenReturn(id);
		assertThat(runner.start(null)).isEqualTo(id);
		assertThatThrownBy(() -> runner.start(null)).isInstanceOf(IllegalStateException.class).hasMessageContaining("실행 중");
		verify(executor, times(1)).execute(any());
	}

	@Test
	@DisplayName("폴링은 만료된 실행을 정리하고 예정된 시각을 전달한다")
	void schedulerRecoversAndPassesScheduledInstant() {
		Instant start = Instant.parse("2026-12-22T01:00:01Z");
		Clock clock = Clock.fixed(start, ZoneOffset.UTC);
		MemoryCurationScheduler scheduler = new MemoryCurationScheduler(settings, runs, runner, clock);
		when(settings.get()).thenReturn(setting);
		when(runs.start(any(), any(), any(), anyInt())).thenReturn(id);
		scheduler.initialize();
		scheduler.dispatchDue(start.plusSeconds(60));
		verify(runs, times(3)).failExpired();
		verify(runs).start("SCHEDULE", OffsetDateTime.parse("2026-12-22T01:01:00Z"), model, 60);
		verify(executor).execute(any());
	}
}
