package dev.junyoung.omnia.curation.internal.repository;

import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN;
import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN_INSTRUCTION;
import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.RUN_ITEM;

import java.time.ZoneOffset;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.curation.internal.model.RunStart;
import dev.junyoung.omnia.curation.internal.model.RunStatus;
import dev.junyoung.omnia.memory.learning.LearningReport;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CurationRunRepository {

	private final DSLContext dsl;
	private final JdbcClient jdbc;

	public void insertLearning(UUID runId, LearningReport report) {
		jdbc.sql("INSERT INTO curation.run_learning VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
			.params(runId, report.examined(), report.duplicates(), report.proposed(), report.attached(),
				report.findings(), report.suppressed(), report.deferred()).update();
	}

	public UUID insert(RunStart start) {
		return dsl.insertInto(RUN)
			.set(RUN.TRIGGER_TYPE, start.triggerType().name())
			.set(RUN.AGENT_ID, start.agentId())
			.set(RUN.LLM_MODEL_ID, start.llmModelId())
			.set(RUN.STATUS, RunStatus.RUNNING.name())
			.returning(RUN.ID)
			.fetchSingle()
			.getId();
	}

	/** 실행 중인 행만 바꾸며, 바뀐 행이 없으면 false. */
	public boolean finish(UUID runId, RunStatus status, String errorMessage) {
		return dsl.update(RUN)
			.set(RUN.STATUS, status.name())
			.set(RUN.FINISHED_AT, DSL.currentOffsetDateTime())
			.set(RUN.ERROR_MESSAGE, errorMessage)
			.where(RUN.ID.eq(runId).and(RUN.STATUS.eq(RunStatus.RUNNING.name())))
			.execute() > 0;
	}

	/** 실행 중인 행만 바꾸며, 바뀐 행이 없으면 false. */
	public boolean updateModel(UUID runId, String model) {
		return dsl.update(RUN).set(RUN.MODEL, model)
			.where(RUN.ID.eq(runId).and(RUN.STATUS.eq(RunStatus.RUNNING.name())))
			.execute() > 0;
	}

	public int abortRunning(String errorMessage) {
		return dsl.update(RUN)
			.set(RUN.STATUS, RunStatus.ABORTED.name())
			.set(RUN.FINISHED_AT, DSL.currentOffsetDateTime())
			.set(RUN.ERROR_MESSAGE, errorMessage)
			.where(RUN.STATUS.eq(RunStatus.RUNNING.name()))
			.execute();
	}

	public void insertInstruction(UUID runId, InstructionDomain domain, Integer version) {
		dsl.insertInto(RUN_INSTRUCTION)
			.set(RUN_INSTRUCTION.RUN_ID, runId)
			.set(RUN_INSTRUCTION.DOMAIN, domain.name())
			.set(RUN_INSTRUCTION.VERSION, version)
			.execute();
	}

	public void insertItem(UUID runId, ItemRecord item) {
		dsl.insertInto(RUN_ITEM)
			.set(RUN_ITEM.RUN_ID, runId)
			.set(RUN_ITEM.INBOX_ID, item.inboxId())
			.set(RUN_ITEM.OUTCOME, item.outcome().name())
			.set(RUN_ITEM.RESULT, item.result())
			.set(RUN_ITEM.ERROR_MESSAGE, item.errorMessage())
			.set(RUN_ITEM.STARTED_AT, item.startedAt().atOffset(ZoneOffset.UTC))
			.set(RUN_ITEM.FINISHED_AT, item.finishedAt().atOffset(ZoneOffset.UTC))
			.set(RUN_ITEM.INPUT_TOKENS, item.inputTokens())
			.set(RUN_ITEM.OUTPUT_TOKENS, item.outputTokens())
			.execute();
	}
}
