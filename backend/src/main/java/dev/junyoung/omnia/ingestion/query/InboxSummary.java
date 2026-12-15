package dev.junyoung.omnia.ingestion.query;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;

/** preview는 본문 앞부분이다. */
public record InboxSummary(UUID id, String title, String preview, InboxStatus status, UUID submittedBy,
	int attemptCount, OffsetDateTime createdAt, OffsetDateTime processedAt) {
}
