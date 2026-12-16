package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.INBOX;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;
import dev.junyoung.omnia.ingestion.submission.SubmissionStatus;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class InboxRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {
	};
	// now()는 트랜잭션 시작 시각이라, 그 뒤에 커밋된 항목을 선점하면 started_at이 created_at보다 앞선다.
	private static final Field<OffsetDateTime> CLOCK_TIMESTAMP = DSL.field("clock_timestamp()", OffsetDateTime.class);

	private final DSLContext dsl;

	public OffsetDateTime currentTime() {
		return dsl.select(CLOCK_TIMESTAMP).fetchSingle(CLOCK_TIMESTAMP);
	}

	public UUID save(InboxSubmitCommand command) {
		return dsl.insertInto(INBOX)
			.set(INBOX.TITLE, command.title())
			.set(INBOX.CONTENT, command.content())
			.set(INBOX.METADATA, JSONB.valueOf(JSON.writeValueAsString(command.metadata())))
			.set(INBOX.SUBMITTED_BY, command.submittedBy())
			.returning(INBOX.ID)
			.fetchSingle()
			.getId();
	}

	public Optional<SubmissionStatus> findStatus(UUID id, UUID submittedBy) {
		return dsl.select(INBOX.ID, INBOX.STATUS, INBOX.CREATED_AT, INBOX.PROCESSED_AT)
			.from(INBOX)
			.where(INBOX.ID.eq(id).and(INBOX.SUBMITTED_BY.eq(submittedBy)))
			.fetchOptional(r -> new SubmissionStatus(
				r.get(INBOX.ID),
				InboxStatus.valueOf(r.get(INBOX.STATUS)),
				r.get(INBOX.CREATED_AT),
				r.get(INBOX.PROCESSED_AT)));
	}

	/** 처리 제한 시간을 넘기고 시도 횟수도 소진한 PROCESSING 항목을 FAILED로 확정한다. */
	public void failExhaustedStale(OffsetDateTime staleBefore, int maxAttempts) {
		dsl.update(INBOX)
			.set(INBOX.STATUS, InboxStatus.FAILED.name())
			.setNull(INBOX.STARTED_AT)
			.where(INBOX.STATUS.eq(InboxStatus.PROCESSING.name())
				.and(INBOX.STARTED_AT.lt(staleBefore))
				.and(INBOX.ATTEMPT_COUNT.ge(maxAttempts)))
			.execute();
	}

	/** 가장 오래된 처리 가능 항목을 잠그고 PROCESSING으로 바꾼다. 다른 트랜잭션이 잠근 항목은 건너뛴다. */
	public Optional<ClaimedInbox> claimNext(OffsetDateTime staleBefore, int maxAttempts) {
		return dsl.select(INBOX.ID)
			.from(INBOX)
			.where(INBOX.ATTEMPT_COUNT.lt(maxAttempts)
				.and(INBOX.STATUS.eq(InboxStatus.PENDING.name())
					.or(INBOX.STATUS.eq(InboxStatus.PROCESSING.name()).and(INBOX.STARTED_AT.lt(staleBefore)))))
			.orderBy(INBOX.CREATED_AT)
			.limit(1)
			.forUpdate()
			.skipLocked()
			.fetchOptional(INBOX.ID)
			.map(id -> dsl.update(INBOX)
				.set(INBOX.STATUS, InboxStatus.PROCESSING.name())
				.set(INBOX.STARTED_AT, CLOCK_TIMESTAMP)
				.set(INBOX.ATTEMPT_COUNT, INBOX.ATTEMPT_COUNT.plus(1))
				.where(INBOX.ID.eq(id))
				.returning(INBOX.ID, INBOX.TITLE, INBOX.CONTENT, INBOX.METADATA, INBOX.ATTEMPT_COUNT)
				.fetchSingle())
			.map(r -> new ClaimedInbox(
				r.getId(),
				r.getTitle(),
				r.getContent(),
				JSON.readValue(r.getMetadata().data(), METADATA_TYPE),
				r.getAttemptCount()));
	}

	public Optional<ProcessingState> lockForProcessing(UUID id) {
		return dsl.select(INBOX.STATUS, INBOX.ATTEMPT_COUNT, INBOX.STARTED_AT)
			.from(INBOX)
			.where(INBOX.ID.eq(id))
			.forUpdate()
			.fetchOptional(r -> new ProcessingState(
				InboxStatus.valueOf(r.get(INBOX.STATUS)),
				r.get(INBOX.ATTEMPT_COUNT),
				r.get(INBOX.STARTED_AT)));
	}

	public void release(UUID id) {
		dsl.update(INBOX)
			.set(INBOX.STATUS, InboxStatus.PENDING.name())
			.setNull(INBOX.STARTED_AT)
			.set(INBOX.ATTEMPT_COUNT, INBOX.ATTEMPT_COUNT.minus(1))
			.where(INBOX.ID.eq(id))
			.execute();
	}

	/** 처리를 끝내고 상태를 바꾼다. COMPLETED·REJECTED일 때만 processedAt이 채워진다. */
	public void finishProcessing(UUID id, InboxStatus status, OffsetDateTime processedAt) {
		dsl.update(INBOX)
			.set(INBOX.STATUS, status.name())
			.setNull(INBOX.STARTED_AT)
			.set(INBOX.PROCESSED_AT, processedAt)
			.where(INBOX.ID.eq(id))
			.execute();
	}
}
