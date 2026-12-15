package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.query.InboxSummary;

public record InboxResponse(UUID id, String title, String preview, InboxStatus status, UUID submittedBy,
	int attemptCount, OffsetDateTime createdAt, OffsetDateTime processedAt) {

	public static InboxResponse from(InboxSummary s) {
		return new InboxResponse(s.id(), s.title(), s.preview(), s.status(), s.submittedBy(), s.attemptCount(),
			s.createdAt(), s.processedAt());
	}
}
