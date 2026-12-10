package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.INBOX;

import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.SubmissionStatus;
import dev.junyoung.omnia.ingestion.internal.domain.InboxItem;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class InboxRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DSLContext dsl;

	public UUID save(InboxItem item) {
		return dsl.insertInto(INBOX)
			.set(INBOX.TITLE, item.title())
			.set(INBOX.CONTENT, item.content())
			.set(INBOX.CONTENT_TYPE, item.contentType())
			.set(INBOX.METADATA, JSONB.valueOf(JSON.writeValueAsString(item.metadata())))
			.set(INBOX.SUBMITTED_BY, item.submittedBy())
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
}
