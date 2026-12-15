package dev.junyoung.omnia.runtime.internal.service;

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
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.runtime.internal.model.ScheduledTrigger;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;
import dev.junyoung.omnia.runtime.internal.repository.ScheduleRepository;

@DisplayName("스케줄 실행기")
class RunSchedulerTests {

	private static final Instant START = Instant.parse("2026-12-12T17:59:00Z");

	ScheduleRepository schedules = mock(ScheduleRepository.class);
	AgentRunner runner = mock(AgentRunner.class);
	ExecutorService executor = mock(ExecutorService.class);
	RunScheduler scheduler;

	@BeforeEach
	void setUp() {
		doAnswer(inv -> {
			((Runnable)inv.getArgument(0)).run();
			return null;
		}).when(executor).execute(any());
		scheduler = new RunScheduler(schedules, runner, Clock.fixed(START, ZoneOffset.UTC), executor);
		scheduler.initialize();
	}

	private ScheduledTrigger trigger(String cron, String zone) {
		return new ScheduledTrigger(UUID.randomUUID(), UUID.randomUUID(), cron, zone);
	}

	@Test
	@DisplayName("직전 확인 이후 크론 시각이 지났으면 스케줄 트리거로 실행한다")
	void runsDueTrigger() {
		ScheduledTrigger due = trigger("0 0 3 * * *", "Asia/Seoul");
		when(schedules.findEnabled()).thenReturn(List.of(due));

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner).run(due.profileId(), due.triggerId(), TriggerType.SCHEDULE);
	}

	@Test
	@DisplayName("크론 시각이 아직 안 지났으면 실행하지 않는다")
	void skipsNotDueTrigger() {
		when(schedules.findEnabled()).thenReturn(List.of(trigger("0 0 4 * * *", "Asia/Seoul")));

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any(), any(), any());
	}

	@Test
	@DisplayName("크론은 지정한 시간대 기준으로 판단한다")
	void usesZone() {
		when(schedules.findEnabled()).thenReturn(List.of(trigger("0 0 3 * * *", "UTC")));

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner, never()).run(any(), any(), any());
	}

	@Test
	@DisplayName("같은 시각은 다음 확인에서 다시 실행하지 않는다")
	void doesNotRepeatSameFire() {
		when(schedules.findEnabled()).thenReturn(List.of(trigger("0 0 3 * * *", "Asia/Seoul")));

		scheduler.dispatchDue(START.plusSeconds(120));
		scheduler.dispatchDue(START.plusSeconds(150));

		verify(runner, times(1)).run(any(), any(), any());
	}

	@Test
	@DisplayName("한 확인 구간에 여러 번 지나도 한 번만 실행한다")
	void coalescesMissedFires() {
		when(schedules.findEnabled()).thenReturn(List.of(trigger("0 * * * * *", "UTC")));

		scheduler.dispatchDue(START.plusSeconds(600));

		verify(runner, times(1)).run(any(), any(), any());
	}

	@Test
	@DisplayName("잘못된 크론식이 있어도 나머지 트리거는 실행한다")
	void invalidCronDoesNotBlockOthers() {
		ScheduledTrigger broken = trigger("not a cron", "Asia/Seoul");
		ScheduledTrigger invalidZone = trigger("0 0 3 * * *", "Nowhere/Land");
		ScheduledTrigger due = trigger("0 0 3 * * *", "Asia/Seoul");
		when(schedules.findEnabled()).thenReturn(List.of(broken, invalidZone, due));

		scheduler.dispatchDue(START.plusSeconds(120));

		verify(runner).run(due.profileId(), due.triggerId(), TriggerType.SCHEDULE);
	}

	@Test
	@DisplayName("한 트리거의 실행이 실패해도 다른 트리거를 실행한다")
	void runnerFailureDoesNotBlockOthers() {
		ScheduledTrigger first = trigger("0 0 3 * * *", "Asia/Seoul");
		ScheduledTrigger second = trigger("0 0 3 * * *", "Asia/Seoul");
		when(schedules.findEnabled()).thenReturn(List.of(first, second));
		doThrow(new IllegalStateException("실패")).when(runner).run(first.profileId(), first.triggerId(),
			TriggerType.SCHEDULE);

		assertThatCode(() -> scheduler.dispatchDue(START.plusSeconds(120))).doesNotThrowAnyException();

		verify(runner).run(second.profileId(), second.triggerId(), TriggerType.SCHEDULE);
	}
}
