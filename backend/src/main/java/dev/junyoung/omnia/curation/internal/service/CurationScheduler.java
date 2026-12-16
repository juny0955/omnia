package dev.junyoung.omnia.curation.internal.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.curation.internal.model.TriggerType;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 주기적으로 깨어나 직전 확인 이후 크론 시각이 지났으면 큐레이션을 실행한다. 꺼져 있거나 크론이 없으면 실행하지 않는다.
 * 서버가 꺼져 있던 동안의 시각은 따라잡지 않고, 한 확인 구간에 여러 번 지나도 한 번만 실행한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CurationScheduler {

	private final SettingRepository settings;
	private final CurationRunner runner;
	private final Clock clock;
	private final ExecutorService curationRunExecutor;
	private volatile Instant lastChecked;

	@PostConstruct
	void initialize() {
		lastChecked = clock.instant();
	}

	@Scheduled(fixedDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}",
		initialDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}")
	void poll() {
		try {
			dispatchDue(clock.instant());
		} catch (RuntimeException e) {
			log.error("큐레이션 스케줄 확인에 실패했습니다", e);
		}
	}

	void dispatchDue(Instant now) {
		Instant from = lastChecked;
		lastChecked = now;
		CurationSetting setting = settings.get();
		if (!setting.enabled() || setting.cron() == null)
			return;
		try {
			ZonedDateTime next = CronExpression.parse(setting.cron()).next(from.atZone(ZoneId.of(setting.zone())));
			if (next != null && !next.toInstant().isAfter(now))
				curationRunExecutor.execute(this::runSafely);
		} catch (RuntimeException e) {
			log.warn("큐레이션 스케줄을 처리할 수 없습니다: cron={}", setting.cron(), e);
		}
	}

	private void runSafely() {
		try {
			runner.run(TriggerType.SCHEDULE);
		} catch (RuntimeException e) {
			log.warn("큐레이션 스케줄 실행에 실패했습니다", e);
		}
	}
}
