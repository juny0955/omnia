package dev.junyoung.omnia.curation.internal.service;

import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class MemoryMaintenanceStep {
	public int run(UUID modelId, Duration timeout) {
		throw new IllegalStateException("메모리 유지보수 분석이 아직 구현되지 않았습니다");
	}
}
