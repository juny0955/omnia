package dev.junyoung.omnia.decision.internal.repository;

import static dev.junyoung.omnia.decision.internal.persistence.jooq.Tables.HISTORY;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.decision.internal.model.HistoryEntry;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class DecisionHistoryRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DSLContext dsl;

	/** 호출자의 트랜잭션이 롤백돼도 이력은 남도록 따로 커밋한다. */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void insert(HistoryEntry entry) {
		dsl.insertInto(HISTORY)
			.set(HISTORY.PURPOSE, entry.purpose())
			.set(HISTORY.AGENT_ID, entry.agentId())
			.set(HISTORY.MODEL, entry.model())
			.set(HISTORY.STATUS, entry.status().name())
			.set(HISTORY.ANSWER, entry.answer() == null ? null : JSONB.valueOf(JSON.writeValueAsString(entry.answer())))
			.set(HISTORY.ERROR_MESSAGE, entry.errorMessage())
			.set(HISTORY.INPUT_TOKENS, entry.inputTokens())
			.set(HISTORY.OUTPUT_TOKENS, entry.outputTokens())
			.set(HISTORY.DURATION_MS, entry.durationMs())
			.set(HISTORY.SUBJECT_TYPE, entry.subject() == null ? null : entry.subject().type())
			.set(HISTORY.SUBJECT_ID, entry.subject() == null ? null : entry.subject().id())
			.execute();
	}
}
