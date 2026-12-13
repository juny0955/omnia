package dev.junyoung.omnia.runtime.internal.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.runtime.internal.model.ScheduledTrigger;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;
import dev.junyoung.omnia.runtime.internal.repository.ScheduleRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * 주기적으로 깨어나 직전 확인 이후 크론 시각이 지난 스케줄 트리거를 {@link AgentRunner}로 실행한다.
 * 서버가 꺼져 있던 동안의 시각은 따라잡지 않고, 한 확인 구간에 여러 번 지나도 한 번만 실행한다.
 */
@Slf4j
@Component
public class RunScheduler {

	private final ScheduleRepository schedules;
	private final AgentRunner runner;
	private final Clock clock;
	private final ExecutorService executor;
	private Instant lastChecked;

	@Autowired
	public RunScheduler(ScheduleRepository schedules, AgentRunner runner, Clock clock) {
		this(schedules, runner, clock, Executors.newVirtualThreadPerTaskExecutor());
	}

	RunScheduler(ScheduleRepository schedules, AgentRunner runner, Clock clock, ExecutorService executor) {
		this.schedules = schedules;
		this.runner = runner;
		this.clock = clock;
		this.executor = executor;
		this.lastChecked = clock.instant();
	}

	@Scheduled(fixedDelayString = "${omnia.runtime.scheduler.poll-interval:PT30S}",
		initialDelayString = "${omnia.runtime.scheduler.poll-interval:PT30S}")
	void poll() {
		try {
			dispatchDue(clock.instant());
		} catch (RuntimeException e) {
			log.error("스케줄 확인에 실패했습니다", e);
		}
	}

	void dispatchDue(Instant now) {
		Instant from = lastChecked;
		lastChecked = now;
		for (ScheduledTrigger trigger : schedules.findEnabled()) {
			try {
				ZonedDateTime next = CronExpression.parse(trigger.cron()).next(from.atZone(ZoneId.of(trigger.zone())));
				if (next != null && !next.toInstant().isAfter(now))
					executor.execute(() -> runSafely(trigger));
			} catch (RuntimeException e) {
				log.warn("스케줄 트리거를 처리할 수 없습니다: trigger={}", trigger.triggerId(), e);
			}
		}
	}

	private void runSafely(ScheduledTrigger trigger) {
		try {
			runner.run(trigger.profileId(), trigger.triggerId(), TriggerType.SCHEDULE);
		} catch (RuntimeException e) {
			log.warn("스케줄 실행에 실패했습니다: trigger={}", trigger.triggerId(), e);
		}
	}

	@PreDestroy
	void shutdown() {
		executor.shutdown();
	}
}
