package dev.junyoung.omnia.curation.internal.model;

import java.time.Instant;
import java.util.UUID;

public record ItemRecord(UUID inboxId, ItemOutcome outcome, String result, String errorMessage, Instant startedAt,
	Instant finishedAt, Integer inputTokens, Integer outputTokens) {

	/** 지금 끝난 성공 항목. result는 항목의 최종 상태다. */
	public static ItemRecord succeeded(UUID inboxId, String result, Instant startedAt, Integer inputTokens,
		Integer outputTokens) {
		return new ItemRecord(inboxId, ItemOutcome.SUCCEEDED, result, null, startedAt, Instant.now(), inputTokens,
			outputTokens);
	}

	/** 지금 끝난 실패 항목. result는 알 수 없으면 null이다. */
	public static ItemRecord failed(UUID inboxId, String result, String errorMessage, Instant startedAt,
		Integer inputTokens, Integer outputTokens) {
		return new ItemRecord(inboxId, ItemOutcome.FAILED, result, errorMessage, startedAt, Instant.now(),
			inputTokens, outputTokens);
	}
}
