package dev.junyoung.omnia.curation.internal.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.internal.repository.MemoryRunRepository;
import dev.junyoung.omnia.curation.internal.repository.MemorySettingRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class MemoryCurationScheduler {
	private final MemorySettingRepository settings;
	private final MemoryRunRepository runs;
	private final MemoryCurationRunner runner;
	private final Clock clock;
	private Instant lastChecked;

	@PostConstruct
	void initialize() {
		runs.failExpired();
		lastChecked = clock.instant();
	}

	@Scheduled(fixedDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}",
		initialDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}")
	void poll() {
		try {
			dispatchDue(clock.instant());
		} catch (RuntimeException e) {
			log.warn("메모리 큐레이션 스케줄을 처리할 수 없습니다", e);
		}
	}

	void dispatchDue(Instant now) {
		runs.failExpired();
		Instant from = lastChecked;
		lastChecked = now;
		var setting = settings.get();
		if (!setting.enabled() || setting.cron() == null) return;
		var next = CronExpression.parse(setting.cron()).next(from.atZone(ZoneId.of(setting.zone())));
		if (next != null && !next.toInstant().isAfter(now)) runner.start(next.toOffsetDateTime());
	}
}
