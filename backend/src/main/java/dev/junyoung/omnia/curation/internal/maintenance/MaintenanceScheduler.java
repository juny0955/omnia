package dev.junyoung.omnia.curation.internal.maintenance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.administration.CurationAdministration;
import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.memory.maintenance.MaintenanceAnalysis;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 큐레이션 설정(켜짐, 크론, 모델)을 그대로 따라 같은 시각에 기억 유지보수 분석을 돌린다.
 * 서버가 꺼져 있던 동안의 시각은 따라잡지 않으며, 이전 분석이 끝나지 않았으면 겹쳐 돌리지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MaintenanceScheduler {

	private final CurationAdministration curation;
	private final MaintenanceAnalysis analysis;
	private final ChatMaintenanceLlm llms;
	private final Clock clock;
	private final ExecutorService curationRunExecutor;
	private final AtomicBoolean running = new AtomicBoolean();
	private volatile Instant lastChecked;

	@PostConstruct
	void initialize() {
		lastChecked = clock.instant();
	}

	@Scheduled(fixedDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}",
		initialDelayString = "${omnia.curation.scheduler.poll-interval:PT30S}")
	void poll() {
		try {
			CurationSetting setting = curation.getSetting();
			if (due(setting, clock.instant()) && running.compareAndSet(false, true)) {
				try {
					// 느린 모델 호출이 스케줄러 스레드를 막지 않게 큐레이션 실행 풀에서 돌린다.
					curationRunExecutor.execute(() -> runOnce(setting));
				} catch (RuntimeException e) {
					running.set(false);
					throw e;
				}
			}
		} catch (RuntimeException e) {
			log.error("기억 유지보수 스케줄 확인에 실패했습니다", e);
		}
	}

	boolean due(CurationSetting setting, Instant now) {
		Instant from = lastChecked;
		lastChecked = now;
		// 외부 에이전트 실행은 큐레이션과 마찬가지로 아직 지원하지 않는다.
		if (!setting.enabled() || setting.cron() == null || setting.agentId() != null || setting.llmModelId() == null) {
			return false;
		}
		try {
			ZonedDateTime next = CronExpression.parse(setting.cron()).next(from.atZone(ZoneId.of(setting.zone())));
			return next != null && !next.toInstant().isAfter(now);
		} catch (RuntimeException e) {
			log.warn("기억 유지보수 스케줄을 처리할 수 없습니다: cron={}", setting.cron(), e);
			return false;
		}
	}

	void runOnce(CurationSetting setting) {
		try {
			var llm = llms.open(setting.llmModelId(), Duration.ofSeconds(setting.itemTimeoutSeconds()));
			int created = analysis.analyze(llm, setting.maxItemsPerRun());
			if (created > 0) {
				log.info("기억 유지보수 제안 {}건을 만들었습니다", created);
			}
		} catch (RuntimeException e) {
			log.warn("기억 유지보수 분석에 실패했습니다", e);
		} finally {
			running.set(false);
		}
	}
}
