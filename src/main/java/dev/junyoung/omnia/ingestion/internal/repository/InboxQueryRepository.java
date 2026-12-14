package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.INBOX;

import java.util.List;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.query.InboxListQuery;
import dev.junyoung.omnia.ingestion.query.InboxSummary;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class InboxQueryRepository {

	private static final int PREVIEW_LENGTH = 200;
	private static final Field<String> PREVIEW = DSL.left(INBOX.CONTENT, PREVIEW_LENGTH);

	private final DSLContext dsl;

	public List<InboxSummary> list(InboxListQuery query) {
		return dsl.select(INBOX.ID, INBOX.TITLE, PREVIEW, INBOX.STATUS, INBOX.SUBMITTED_BY, INBOX.ATTEMPT_COUNT,
				INBOX.CREATED_AT, INBOX.PROCESSED_AT)
			.from(INBOX)
			.where(query.status() == null ? DSL.noCondition() : INBOX.STATUS.eq(query.status().name()))
			.orderBy(INBOX.CREATED_AT.desc(), INBOX.ID)
			.limit(query.limit())
			.offset(query.offset())
			.fetch(r -> new InboxSummary(r.value1(), r.value2(), r.value3(), InboxStatus.valueOf(r.value4()),
				r.value5(), r.value6(), r.value7(), r.value8()));
	}
}
