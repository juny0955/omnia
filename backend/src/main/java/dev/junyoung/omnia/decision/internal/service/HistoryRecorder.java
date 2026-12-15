package dev.junyoung.omnia.decision.internal.service;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.decision.internal.model.HistoryEntry;
import dev.junyoung.omnia.decision.internal.repository.DecisionHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 이력 저장이 실패해도 판단 결과에는 영향을 주지 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
class HistoryRecorder {

	private final DecisionHistoryRepository history;

	void record(HistoryEntry entry) {
		try {
			history.insert(entry);
		} catch (Exception e) {
			log.error("판단 이력 저장에 실패했다: purpose={}", entry.purpose(), e);
		}
	}
}
