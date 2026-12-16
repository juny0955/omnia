package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.ExecutorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.curation.internal.model.TriggerType;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;

@DisplayName("큐레이션 스케줄러")
class CurationSchedulerTests {

	private static final Instant START = Instant.parse("2026-12-12T17:59:00Z");

	SettingRepository settings = mock(SettingRepository.class);
	CurationRunner runner = mock(CurationRunner.class);
	ExecutorService executor = mock(ExecutorService.class);
	CurationScheduler scheduler;

	@BeforeEach
	void setUp() {
		doAnswer(inv -> {
			((Runnable)inv.getArgument(0)).run();
			return null;
		}).when(executor).execute(any());
		scheduler = new CurationScheduler(settings, runner, Clock.fixed(START, ZoneOffset.UTC), executor);
		scheduler.initialize();
	}

	private void setting(boolean enabled, String cron, String zone) {
		when(settings.get()).thenReturn(new CurationSetting(enabled, null, null, cron, zone, 10, 60,
			OffsetDateTime.now()));
	}

	@Test
	@DisplayName("직전 확인 이후 크론 시각이 지났으면 스케줄 트리거로 실행한다")
	void runsDue() {
		setting(true, "0 0 3 * * *", "Asia/Seoul");

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner).run(TriggerType.SCHEDULE);
	}

	@Test
	@DisplayName("크론 시각이 아직 안 지났으면 실행하지 않는다")
	void skipsNotDue() {
		setting(true, "0 0 4 * * *", "Asia/Seoul");

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any());
	}

	@Test
	@DisplayName("크론은 지정한 시간대 기준으로 판단한다")
	void usesZone() {
		setting(true, "0 0 3 * * *", "UTC");

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any());
	}

	@Test
	@DisplayName("같은 시각은 다음 확인에서 다시 실행하지 않는다")
	void doesNotRepeatSameFire() {
		setting(true, "0 0 3 * * *", "Asia/Seoul");

		scheduler.dispatchDue(START.plusSeconds(120));
		scheduler.dispatchDue(START.plusSeconds(150));

		verify(runner, times(1)).run(TriggerType.SCHEDULE);
	}

	@Test
	@DisplayName("꺼져 있으면 크론 시각이 지나도 실행하지 않는다")
	void doesNothingWhenDisabled() {
		setting(false, "0 0 3 * * *", "Asia/Seoul");

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any());
	}

	@Test
	@DisplayName("크론이 없으면 스케줄 없이 수동 실행만 되므로 실행하지 않는다")
	void doesNothingWithoutCron() {
		setting(true, null, "Asia/Seoul");

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any());
	}

	@Test
	@DisplayName("크론을 해석할 수 없어도 확인은 계속된다")
	void survivesInvalidCron() {
		setting(true, "not a cron", "Asia/Seoul");

		assertThatCode(() -> scheduler.dispatchDue(START.plusSeconds(120))).doesNotThrowAnyException();
		verify(runner, never()).run(any());
	}

	@Test
	@DisplayName("실행이 예외를 던져도 스케줄러는 멈추지 않는다")
	void survivesRunFailure() {
		setting(true, "0 0 3 * * *", "Asia/Seoul");
		doThrow(new IllegalStateException("실패")).when(runner).run(any());

		assertThatCode(() -> scheduler.dispatchDue(START.plusSeconds(120))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("설정을 읽지 못해도 poll은 예외를 밖으로 내지 않는다")
	void pollSurvivesSettingFailure() {
		when(settings.get()).thenThrow(new IllegalStateException("DB 오류"));

		assertThatCode(() -> scheduler.poll()).doesNotThrowAnyException();
	}
}
