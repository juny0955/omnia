package dev.junyoung.omnia.ingestion.query;

import java.time.OffsetDateTime;
import java.util.List;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;

public record InboxHistory(int attempt, InboxStatus status, String reason, String errorMessage,
	OffsetDateTime startedAt, OffsetDateTime finishedAt, List<ProcessingResult> results) {
}
