package dev.junyoung.omnia.ingestion.processing;

import java.util.Map;
import java.util.UUID;

/** 처리를 위해 가져온 Inbox 항목. attempt는 이번이 몇 번째 시도인지를 나타낸다. */
public record ClaimedInbox(
	UUID id,
	String title,
	String content,
	Map<String, Object> metadata,
	int attempt
) {
}
