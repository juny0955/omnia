package dev.junyoung.omnia.telemetry;

import java.time.Instant;
import java.util.UUID;

public record McpCall(String toolName, UUID agentId, Status status, String errorType,
	long durationMs, int requestBytes, int responseBytes, Integer resultCount, Instant startedAt) {
	public enum Status { SUCCEEDED, FAILED, DENIED }
}
