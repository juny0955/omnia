package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.RUN;
import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.RUN_ITEM;

import java.time.ZoneOffset;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.RunStart;
import dev.junyoung.omnia.runtime.internal.model.RunStatus;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class RunRepository {

	private final DSLContext dsl;

	public UUID insert(RunStart start) {
		return dsl.insertInto(RUN)
			.set(RUN.AGENT_ID, start.agentId())
			.set(RUN.PROFILE_ID, start.profileId())
			.set(RUN.TRIGGER_ID, start.triggerId())
			.set(RUN.KIND, start.kind())
			.set(RUN.TRIGGER_TYPE, start.triggerType().name())
			.set(RUN.LLM_MODEL_ID, start.llmModelId())
			.set(RUN.MODEL, start.model())
			.set(RUN.PROMPT_ASSET_ID, start.promptAssetId())
			.set(RUN.PROMPT_VERSION, start.promptVersion())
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

	/** 실행 중인 행만 바꾸며, 바뀐 행이 없으면 false. */
	public boolean updatePromptVersion(UUID runId, int version) {
		return dsl.update(RUN).set(RUN.PROMPT_VERSION, version)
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

	public void insertItem(UUID runId, ItemRecord item) {
		dsl.insertInto(RUN_ITEM)
			.set(RUN_ITEM.RUN_ID, runId)
			.set(RUN_ITEM.SUBJECT_TYPE, item.subjectType())
			.set(RUN_ITEM.SUBJECT_ID, item.subjectId())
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
