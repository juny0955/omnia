package dev.junyoung.omnia.ingestion.submission;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;

/** 제출한 Inbox 항목의 처리 상태. 처리가 끝나기 전에는 processedAt이 null이다. */
public record SubmissionStatus(
	UUID id,
	InboxStatus status,
	OffsetDateTime createdAt,
	OffsetDateTime processedAt
) {
}
