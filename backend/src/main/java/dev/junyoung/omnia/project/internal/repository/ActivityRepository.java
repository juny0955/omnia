package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.ACTIVITY;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.internal.model.ActivityEntry;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class ActivityRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DSLContext dsl;

	/** 변경과 같은 트랜잭션에서만 호출할 수 있어, 변경이 롤백되면 기록도 함께 사라진다. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void insert(ActivityEntry entry) {
		dsl.insertInto(ACTIVITY)
			.set(ACTIVITY.PROJECT_ID, entry.projectId())
			.set(ACTIVITY.SUBJECT_TYPE, entry.subjectType().name())
			.set(ACTIVITY.SUBJECT_ID, entry.subjectId())
			.set(ACTIVITY.ACTION, entry.action())
			.set(ACTIVITY.AGENT_ID, entry.agentId())
			.set(ACTIVITY.PAYLOAD, JSONB.valueOf(JSON.writeValueAsString(entry.payload())))
			.execute();
	}
}
