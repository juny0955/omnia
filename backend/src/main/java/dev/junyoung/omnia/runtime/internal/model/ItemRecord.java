package dev.junyoung.omnia.runtime.internal.model;

import java.time.Instant;
import java.util.UUID;

public record ItemRecord(String subjectType, UUID subjectId, ItemOutcome outcome, String result, String errorMessage,
	Instant startedAt, Instant finishedAt, Integer inputTokens, Integer outputTokens) {

	/** 지금 끝난 성공 항목. result는 종류별 세부 결과다. */
	public static ItemRecord succeeded(String subjectType, UUID subjectId, String result, Instant startedAt,
		Integer inputTokens, Integer outputTokens) {
		return new ItemRecord(subjectType, subjectId, ItemOutcome.SUCCEEDED, result, null, startedAt, Instant.now(),
			inputTokens, outputTokens);
	}

	/** 지금 끝난 실패 항목. result는 알 수 없으면 null이다. */
	public static ItemRecord failed(String subjectType, UUID subjectId, String result, String errorMessage,
		Instant startedAt, Integer inputTokens, Integer outputTokens) {
		return new ItemRecord(subjectType, subjectId, ItemOutcome.FAILED, result, errorMessage, startedAt,
			Instant.now(), inputTokens, outputTokens);
	}
}
