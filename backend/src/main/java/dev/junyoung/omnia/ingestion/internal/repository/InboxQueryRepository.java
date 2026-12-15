package dev.junyoung.omnia.ingestion.internal.repository;

import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.HISTORY;
import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.INBOX;
import static dev.junyoung.omnia.ingestion.internal.persistence.jooq.Tables.RESULTS;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ProcessingOperation;
import dev.junyoung.omnia.ingestion.processing.ProcessingResult;
import dev.junyoung.omnia.ingestion.query.InboxDetail;
import dev.junyoung.omnia.ingestion.query.InboxHistory;
import dev.junyoung.omnia.ingestion.query.InboxListQuery;
import dev.junyoung.omnia.ingestion.query.InboxStats;
import dev.junyoung.omnia.ingestion.query.InboxSummary;
import dev.junyoung.omnia.ingestion.query.TargetHistory;

import lombok.RequiredArgsConstructor;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class InboxQueryRepository {

	private static final int PREVIEW_LENGTH = 200;
	private static final Field<String> PREVIEW = DSL.left(INBOX.CONTENT, PREVIEW_LENGTH);

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {
	};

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

	public InboxStats stats() {
		Map<String, Integer> counts = dsl.select(INBOX.STATUS, DSL.count())
			.from(INBOX)
			.groupBy(INBOX.STATUS)
			.fetchMap(INBOX.STATUS, DSL.count());
		return new InboxStats(
			counts.getOrDefault(InboxStatus.PENDING.name(), 0),
			counts.getOrDefault(InboxStatus.PROCESSING.name(), 0),
			counts.getOrDefault(InboxStatus.FAILED.name(), 0));
	}

	public Optional<InboxDetail> find(UUID id) {
		return dsl.select(INBOX.ID, INBOX.TITLE, PREVIEW, INBOX.STATUS, INBOX.SUBMITTED_BY, INBOX.ATTEMPT_COUNT,
				INBOX.CREATED_AT, INBOX.PROCESSED_AT, INBOX.CONTENT, INBOX.METADATA)
			.from(INBOX)
			.where(INBOX.ID.eq(id))
			.fetchOptional(r -> new InboxDetail(
				new InboxSummary(r.value1(), r.value2(), r.value3(), InboxStatus.valueOf(r.value4()),
					r.value5(), r.value6(), r.value7(), r.value8()),
				r.value9(),
				JSON.readValue(r.value10().data(), METADATA_TYPE),
				history(id)));
	}

	public List<TargetHistory> historyOf(String targetDomain, String targetType, UUID targetId) {
		return dsl.select(RESULTS.OPERATION, HISTORY.FINISHED_AT)
			.from(RESULTS)
			.join(HISTORY).on(HISTORY.ID.eq(RESULTS.HISTORY_ID))
			.where(RESULTS.TARGET_DOMAIN.eq(targetDomain))
			.and(RESULTS.TARGET_TYPE.eq(targetType))
			.and(RESULTS.TARGET_ID.eq(targetId))
			.orderBy(HISTORY.FINISHED_AT.desc(), RESULTS.ID)
			.fetch(r -> new TargetHistory(ProcessingOperation.valueOf(r.value1()), r.value2()));
	}

	private List<InboxHistory> history(UUID inboxId) {
		Map<UUID, List<ProcessingResult>> results = dsl.select(RESULTS.HISTORY_ID, RESULTS.TARGET_DOMAIN,
				RESULTS.TARGET_TYPE, RESULTS.TARGET_ID, RESULTS.OPERATION)
			.from(RESULTS)
			.join(HISTORY).on(HISTORY.ID.eq(RESULTS.HISTORY_ID))
			.where(HISTORY.INBOX_ID.eq(inboxId))
			.orderBy(RESULTS.CREATED_AT, RESULTS.ID)
			.fetch().stream()
			.collect(Collectors.groupingBy(r -> r.value1(), Collectors.mapping(
				r -> new ProcessingResult(r.value2(), r.value3(), r.value4(), ProcessingOperation.valueOf(r.value5())),
				Collectors.toList())));
		return dsl.selectFrom(HISTORY)
			.where(HISTORY.INBOX_ID.eq(inboxId))
			.orderBy(HISTORY.ATTEMPT)
			.fetch(r -> new InboxHistory(r.getAttempt(), InboxStatus.valueOf(r.getStatus()), r.getReason(),
				r.getErrorMessage(), r.getStartedAt(), r.getFinishedAt(),
				results.getOrDefault(r.getId(), List.of())));
	}
}
