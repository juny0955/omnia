package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.HISTORY;
import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.RESULTS;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class HistoryRepository {

	private final DSLContext dsl;

	public UUID insert(UUID inboxId, UUID processedBy, int attempt, InboxStatus status, String reason,
		String errorMessage, OffsetDateTime startedAt, OffsetDateTime finishedAt) {
		return dsl.insertInto(HISTORY)
			.set(HISTORY.INBOX_ID, inboxId)
			.set(HISTORY.PROCESSED_BY, processedBy)
			.set(HISTORY.ATTEMPT, attempt)
			.set(HISTORY.STATUS, status.name())
			.set(HISTORY.REASON, reason)
			.set(HISTORY.ERROR_MESSAGE, errorMessage)
			.set(HISTORY.STARTED_AT, startedAt)
			.set(HISTORY.FINISHED_AT, finishedAt)
			.returning(HISTORY.ID)
			.fetchSingle()
			.getId();
	}

	public void insertResults(UUID historyId, List<ProcessingResult> results) {
		if (results.isEmpty()) {
			return;
		}
		var insert = dsl.insertInto(RESULTS,
			RESULTS.HISTORY_ID, RESULTS.TARGET_DOMAIN, RESULTS.TARGET_TYPE, RESULTS.TARGET_ID, RESULTS.OPERATION);
		for (ProcessingResult result : results) {
			insert = insert.values(historyId, result.targetDomain(), result.targetType(), result.targetId(),
				result.operation().name());
		}
		insert.execute();
	}
}
