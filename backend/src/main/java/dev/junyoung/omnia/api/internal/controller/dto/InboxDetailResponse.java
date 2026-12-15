package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.query.InboxDetail;
import dev.junyoung.omnia.ingestion.query.InboxHistory;
import dev.junyoung.omnia.ingestion.query.InboxSummary;

public record InboxDetailResponse(UUID id, String title, String preview, InboxStatus status, UUID submittedBy,
	int attemptCount, OffsetDateTime createdAt, OffsetDateTime processedAt, String content,
	Map<String, Object> metadata, List<InboxHistory> history) {

	public static InboxDetailResponse from(InboxDetail detail) {
		InboxSummary s = detail.summary();
		return new InboxDetailResponse(s.id(), s.title(), s.preview(), s.status(), s.submittedBy(), s.attemptCount(),
			s.createdAt(), s.processedAt(), detail.content(), detail.metadata(), detail.history());
	}
}
