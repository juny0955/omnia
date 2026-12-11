package dev.junyoung.omnia.mcp.internal.curation;

import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;

/** 가져온 Inbox 항목. 제출자가 제목을 생략했으면 title이 빠진다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimedItem(UUID id, @Nullable String title, String content, Map<String, Object> metadata, int attempt) {

	static ClaimedItem from(ClaimedInbox inbox) {
		return new ClaimedItem(inbox.id(), inbox.title(), inbox.content(), inbox.metadata(), inbox.attempt());
	}
}
