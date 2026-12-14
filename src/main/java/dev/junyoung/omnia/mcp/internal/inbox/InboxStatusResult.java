package dev.junyoung.omnia.mcp.internal.inbox;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.submission.SubmissionStatus;

/** inbox_status 도구의 출력. 처리가 끝나기 전에는 processedAt이 응답에서 빠진다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record InboxStatusResult(UUID id, InboxStatus status, OffsetDateTime createdAt, @Nullable OffsetDateTime processedAt) {

	static InboxStatusResult from(SubmissionStatus status) {
		return new InboxStatusResult(status.id(), status.status(), status.createdAt(), status.processedAt());
	}
}
