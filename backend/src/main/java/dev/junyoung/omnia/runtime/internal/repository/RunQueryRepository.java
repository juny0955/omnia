package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.RUN;
import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.RUN_ITEM;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.history.RunItemSummary;
import dev.junyoung.omnia.runtime.history.RunQuery;
import dev.junyoung.omnia.runtime.history.RunSummary;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class RunQueryRepository {

	private final DSLContext dsl;

	private static final Field<Integer> SUCCEEDED = DSL.field(DSL.selectCount().from(RUN_ITEM)
		.where(RUN_ITEM.RUN_ID.eq(RUN.ID).and(RUN_ITEM.OUTCOME.eq("SUCCEEDED"))));
	private static final Field<Integer> FAILED = DSL.field(DSL.selectCount().from(RUN_ITEM)
		.where(RUN_ITEM.RUN_ID.eq(RUN.ID).and(RUN_ITEM.OUTCOME.eq("FAILED"))));
	private static final Field<BigDecimal> INPUT_TOKENS = DSL.field(
		DSL.select(DSL.coalesce(DSL.sum(RUN_ITEM.INPUT_TOKENS), BigDecimal.ZERO)).from(RUN_ITEM)
			.where(RUN_ITEM.RUN_ID.eq(RUN.ID)));
	private static final Field<BigDecimal> OUTPUT_TOKENS = DSL.field(
		DSL.select(DSL.coalesce(DSL.sum(RUN_ITEM.OUTPUT_TOKENS), BigDecimal.ZERO)).from(RUN_ITEM)
			.where(RUN_ITEM.RUN_ID.eq(RUN.ID)));

	public List<RunSummary> list(RunQuery query) {
		List<Condition> conditions = new ArrayList<>();
		if (query.agentId() != null)
			conditions.add(RUN.AGENT_ID.eq(query.agentId()));
		if (query.profileId() != null)
			conditions.add(RUN.PROFILE_ID.eq(query.profileId()));
		if (query.status() != null)
			conditions.add(RUN.STATUS.eq(query.status()));
		return select()
			.where(conditions)
			.orderBy(RUN.STARTED_AT.desc(), RUN.ID)
			.limit(query.limit())
			.offset(query.offset())
			.fetch(RunQueryRepository::toSummary);
	}

	public Optional<RunSummary> find(UUID runId) {
		return select().where(RUN.ID.eq(runId)).fetchOptional(RunQueryRepository::toSummary);
	}

	public List<RunItemSummary> items(UUID runId) {
		return dsl.selectFrom(RUN_ITEM)
			.where(RUN_ITEM.RUN_ID.eq(runId))
			.orderBy(RUN_ITEM.STARTED_AT, RUN_ITEM.ID)
			.fetch(r -> new RunItemSummary(r.getId(), r.getSubjectType(), r.getSubjectId(), r.getOutcome(),
				r.getResult(), r.getErrorMessage(), r.getStartedAt(), r.getFinishedAt(), r.getInputTokens(),
				r.getOutputTokens()));
	}

	private org.jooq.SelectJoinStep<? extends Record> select() {
		return dsl.select(RUN.ID, RUN.AGENT_ID, RUN.PROFILE_ID, RUN.TRIGGER_ID, RUN.KIND, RUN.TRIGGER_TYPE,
				RUN.STATUS, RUN.LLM_MODEL_ID, RUN.MODEL, RUN.PROMPT_ASSET_ID, RUN.PROMPT_VERSION, RUN.STARTED_AT,
				RUN.FINISHED_AT, RUN.ERROR_MESSAGE, SUCCEEDED, FAILED, INPUT_TOKENS, OUTPUT_TOKENS)
			.from(RUN);
	}

	private static RunSummary toSummary(Record r) {
		return new RunSummary(r.get(RUN.ID), r.get(RUN.AGENT_ID), r.get(RUN.PROFILE_ID), r.get(RUN.TRIGGER_ID),
			r.get(RUN.KIND), r.get(RUN.TRIGGER_TYPE), r.get(RUN.STATUS), r.get(RUN.LLM_MODEL_ID), r.get(RUN.MODEL),
			r.get(RUN.PROMPT_ASSET_ID), r.get(RUN.PROMPT_VERSION), r.get(RUN.STARTED_AT), r.get(RUN.FINISHED_AT),
			r.get(RUN.ERROR_MESSAGE), r.get(SUCCEEDED), r.get(FAILED), r.get(INPUT_TOKENS).longValue(),
			r.get(OUTPUT_TOKENS).longValue());
	}
}
