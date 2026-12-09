package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.INBOX;

import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;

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
}
