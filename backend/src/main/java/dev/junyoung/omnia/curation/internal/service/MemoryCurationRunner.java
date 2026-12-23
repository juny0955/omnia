package dev.junyoung.omnia.curation.internal.service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import dev.junyoung.omnia.curation.internal.repository.MemoryRunRepository;
import dev.junyoung.omnia.curation.administration.MemoryCurationUnavailableException;
import dev.junyoung.omnia.curation.internal.repository.MemorySettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryCurationRunner {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final MemorySettingRepository settings;
	private final MemoryRunRepository runs;
	private final LearningStep learning;
	private final MemoryMaintenanceStep maintenance;
	private final ExecutorService curationRunExecutor;
	private final java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean();

	public UUID start(OffsetDateTime scheduledAt) {
		var setting = settings.get();
		if (!setting.enabled()) throw new MemoryCurationUnavailableException("메모리 큐레이션이 꺼져 있습니다");
		if (!active.compareAndSet(false, true)) throw new MemoryCurationUnavailableException("메모리 큐레이션이 실행 중입니다");
		try {
			runs.failExpired();
			UUID id;
			try {
				id = runs.start(scheduledAt == null ? "MANUAL" : "SCHEDULE", scheduledAt, setting.modelId(), setting.timeoutSeconds());
			} catch (DuplicateKeyException e) {
				throw new MemoryCurationUnavailableException("메모리 큐레이션이 실행 중이거나 예약 시각이 이미 처리되었습니다", e);
			}
			try {
				curationRunExecutor.execute(() -> {
					try { execute(id, setting); }
					finally { active.set(false); }
				});
			} catch (RuntimeException e) {
				runs.finish(id, "FAILED", message(e));
				throw e;
			}
			return id;
		} catch (RuntimeException e) {
			active.set(false);
			throw e;
		}
	}

	void execute(UUID id, MemorySettingRepository.Setting setting) {
		long deadline = System.nanoTime() + Duration.ofSeconds(setting.timeoutSeconds()).toNanos();
		String learningStatus;
		String learningError = null;
		String maintenanceStatus;
		String maintenanceError = null;
		try {
			var report = learning.run(setting.modelId(), remaining(deadline));
			learningError = report.failed() > 0 ? report.error() : null;
			learningStatus = report.failed() > 0 ? "FAILED" : report.analyzed() ? "SUCCEEDED" : "SKIPPED";
			if (!runs.learning(id, learningStatus, JSON.writeValueAsString(report), learningError)) return;
		} catch (Exception e) {
			learningStatus = "FAILED";
			learningError = message(e);
			if (!runs.learning(id, "FAILED", null, learningError)) return;
		}
		try {
			var result = maintenance.run(setting.modelId(), remaining(deadline));
			maintenanceStatus = result.analyzed() > 0 ? "SUCCEEDED" : "SKIPPED";
			runs.maintenance(id, maintenanceStatus, JSON.writeValueAsString(result), null);
		} catch (Exception e) {
			maintenanceStatus = "FAILED";
			maintenanceError = message(e);
			runs.maintenance(id, "FAILED", null, maintenanceError);
		}
		String error = learningError != null ? learningError : maintenanceError;
		String status = learningStatus.equals("FAILED") || maintenanceStatus.equals("FAILED") ? "FAILED"
			: learningStatus.equals("SKIPPED") && maintenanceStatus.equals("SKIPPED") ? "SKIPPED" : "SUCCEEDED";
		runs.finish(id, status, error);
	}

	private static Duration remaining(long deadline) {
		long nanos = deadline - System.nanoTime();
		if (nanos <= 0) throw new IllegalStateException("메모리 큐레이션 제한 시간을 넘었습니다");
		return Duration.ofNanos(nanos);
	}

	private static String message(Exception e) {
		return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
	}
}
