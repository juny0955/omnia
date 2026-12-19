package dev.junyoung.omnia.curation.internal.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.administration.CurationAdministration;
import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.memory.maintenance.MaintenanceAnalysis;
import dev.junyoung.omnia.memory.maintenance.MaintenanceLlm;

@DisplayName("기억 유지보수 스케줄러")
class MaintenanceSchedulerTests {

	private static final Instant START = Instant.parse("2026-12-12T17:59:00Z");

	CurationAdministration curation = mock(CurationAdministration.class);
	MaintenanceAnalysis analysis = mock(MaintenanceAnalysis.class);
	ChatMaintenanceLlm llms = mock(ChatMaintenanceLlm.class);
	ExecutorService executor = mock(ExecutorService.class);
	Clock clock = mock(Clock.class);
	MaintenanceScheduler scheduler = new MaintenanceScheduler(curation, analysis, llms, clock, executor);

	@BeforeEach
	void setUp() {
		when(clock.instant()).thenReturn(START, START.plusSeconds(120), START.plusSeconds(240));
		scheduler.initialize();
	}

	private CurationSetting setting(boolean enabled, UUID model, UUID agent, String cron) {
		return new CurationSetting(enabled, model, agent, cron, "Asia/Seoul", 7, 60, OffsetDateTime.now());
	}

	@Test
	@DisplayName("켜져 있고 직전 확인 이후 크론 시각이 지났으면 실행 대상이다")
	void dueWhenCronPassed() {
		assertThat(scheduler.due(setting(true, UUID.randomUUID(), null, "0 0 3 * * *"), START.plusSeconds(120))).isTrue();
	}

	@Test
	@DisplayName("크론 시각 전이거나 꺼짐·크론 없음·모델 없음·외부 에이전트면 실행하지 않는다")
	void notDue() {
		UUID model = UUID.randomUUID();
		assertThat(scheduler.due(setting(true, model, null, "0 0 4 * * *"), START.plusSeconds(120))).isFalse();
		assertThat(scheduler.due(setting(false, model, null, "0 0 3 * * *"), START.plusSeconds(240))).isFalse();
		assertThat(scheduler.due(setting(true, model, null, null), START.plusSeconds(360))).isFalse();
		assertThat(scheduler.due(setting(true, null, null, "0 0 3 * * *"), START.plusSeconds(480))).isFalse();
		assertThat(scheduler.due(setting(true, model, UUID.randomUUID(), "0 0 3 * * *"), START.plusSeconds(600))).isFalse();
	}

	@Test
	@DisplayName("잘못된 크론은 예외 없이 실행하지 않는다")
	void invalidCron() {
		assertThat(scheduler.due(setting(true, UUID.randomUUID(), null, "bad"), START.plusSeconds(120))).isFalse();
	}

	@Test
	@DisplayName("실행은 설정의 모델·항목 제한 시간·최대 항목 수로 분석한다")
	void runOncePassesSettings() {
		UUID model = UUID.randomUUID();
		MaintenanceLlm llm = mock(MaintenanceLlm.class);
		when(llms.open(model, Duration.ofSeconds(60))).thenReturn(llm);
		when(analysis.analyze(llm, 7)).thenReturn(1);

		scheduler.runOnce(setting(true, model, null, "0 0 3 * * *"));

		verify(analysis).analyze(llm, 7);
	}

	@Test
	@DisplayName("스케줄러 스레드에서 분석하지 않고 큐레이션 실행 풀에 맡긴다")
	void pollDispatchesToExecutor() {
		when(curation.getSetting()).thenReturn(setting(true, UUID.randomUUID(), null, "* * * * * *"));

		scheduler.poll();

		verify(executor).execute(any(Runnable.class));
		verify(analysis, never()).analyze(any(), eq(7));
	}

	@Test
	@DisplayName("실행 풀에 맡기지 못하면 다음 확인에서 다시 시도한다")
	void rejectedDispatchReleasesGuard() {
		when(curation.getSetting()).thenReturn(setting(true, UUID.randomUUID(), null, "* * * * * *"));
		doThrow(new RejectedExecutionException()).doNothing().when(executor).execute(any(Runnable.class));

		scheduler.poll();
		scheduler.poll();

		verify(executor, times(2)).execute(any(Runnable.class));
	}
}
