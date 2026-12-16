package dev.junyoung.omnia.curation.internal.repository;

import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN;
import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN_INSTRUCTION;
import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN_ITEM;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.curation.history.CurationRunInstruction;
import dev.junyoung.omnia.curation.history.CurationRunItemSummary;
import dev.junyoung.omnia.curation.history.CurationRunQuery;
import dev.junyoung.omnia.curation.history.CurationRunSummary;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CurationRunQueryRepository {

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

	public List<CurationRunSummary> list(CurationRunQuery query) {
		Condition condition = query.status() == null ? DSL.trueCondition() : RUN.STATUS.eq(query.status());
		return select()
			.where(condition)
			.orderBy(RUN.STARTED_AT.desc(), RUN.ID)
			.limit(query.limit())
			.offset(query.offset())
			.fetch(CurationRunQueryRepository::toSummary);
	}

	public Optional<CurationRunSummary> find(UUID runId) {
		return select().where(RUN.ID.eq(runId)).fetchOptional(CurationRunQueryRepository::toSummary);
	}

	public List<CurationRunInstruction> instructions(UUID runId) {
		return dsl.selectFrom(RUN_INSTRUCTION)
			.where(RUN_INSTRUCTION.RUN_ID.eq(runId))
			.orderBy(RUN_INSTRUCTION.DOMAIN)
			.fetch(r -> new CurationRunInstruction(r.getDomain(), r.getVersion()));
	}

	public List<CurationRunItemSummary> items(UUID runId) {
		return dsl.selectFrom(RUN_ITEM)
			.where(RUN_ITEM.RUN_ID.eq(runId))
			.orderBy(RUN_ITEM.STARTED_AT, RUN_ITEM.ID)
			.fetch(r -> new CurationRunItemSummary(r.getId(), r.getInboxId(), r.getOutcome(), r.getResult(),
				r.getErrorMessage(), r.getStartedAt(), r.getFinishedAt(), r.getInputTokens(), r.getOutputTokens()));
	}

	private org.jooq.SelectJoinStep<? extends Record> select() {
		return dsl.select(RUN.ID, RUN.TRIGGER_TYPE, RUN.AGENT_ID, RUN.LLM_MODEL_ID, RUN.MODEL, RUN.STATUS,
				RUN.STARTED_AT, RUN.FINISHED_AT, RUN.ERROR_MESSAGE, SUCCEEDED, FAILED, INPUT_TOKENS, OUTPUT_TOKENS)
			.from(RUN);
	}

	private static CurationRunSummary toSummary(Record r) {
		return new CurationRunSummary(r.get(RUN.ID), r.get(RUN.TRIGGER_TYPE), r.get(RUN.AGENT_ID),
			r.get(RUN.LLM_MODEL_ID), r.get(RUN.MODEL), r.get(RUN.STATUS), r.get(RUN.STARTED_AT),
			r.get(RUN.FINISHED_AT), r.get(RUN.ERROR_MESSAGE), r.get(SUCCEEDED), r.get(FAILED),
			r.get(INPUT_TOKENS).longValue(), r.get(OUTPUT_TOKENS).longValue());
	}
}
