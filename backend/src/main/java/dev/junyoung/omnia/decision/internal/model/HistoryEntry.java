package dev.junyoung.omnia.decision.internal.model;

import java.util.Map;
import java.util.UUID;

/** 성공이면 answer, 실패면 errorMessage를 채운다. */
public record HistoryEntry(String purpose, UUID agentId, String model, DecisionStatus status,
	Map<String, Object> answer, String errorMessage, Integer inputTokens, Integer outputTokens, int durationMs) {
}
