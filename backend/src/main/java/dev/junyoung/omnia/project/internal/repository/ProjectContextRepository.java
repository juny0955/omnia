package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.ACTIVITY;
import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.TASK;
import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.TASK_NOTE;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.project.context.ActiveTask;
import dev.junyoung.omnia.project.context.RecentActivity;
import dev.junyoung.omnia.project.context.RecentTaskNote;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class ProjectContextRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> PAYLOAD_TYPE = new TypeReference<>() {
	};

	private final DSLContext dsl;

	public List<ActiveTask> tasks(UUID projectId, Collection<TaskStatus> statuses) {
		return dsl.select(TASK.ID, TASK.PARENT_ID, TASK.TITLE, TASK.STATUS, TASK.PRIORITY)
			.from(TASK)
			.where(TASK.PROJECT_ID.eq(projectId))
			.and(TASK.STATUS.in(statuses.stream().map(TaskStatus::name).toList()))
			.orderBy(TaskRepository.PRIORITY_RANK, TASK.CREATED_AT, TASK.ID)
			.fetch(r -> new ActiveTask(r.get(TASK.ID), r.get(TASK.PARENT_ID), r.get(TASK.TITLE),
				TaskStatus.valueOf(r.get(TASK.STATUS)), TaskPriority.valueOf(r.get(TASK.PRIORITY))));
	}

	public List<RecentTaskNote> recentNotes(UUID projectId, Collection<NoteType> types, int limit) {
		return dsl.select(TASK_NOTE.ID, TASK_NOTE.TASK_ID, TASK.TITLE, TASK_NOTE.AGENT_ID, TASK_NOTE.TYPE,
				TASK_NOTE.BODY, TASK_NOTE.CREATED_AT)
			.from(TASK_NOTE)
			.join(TASK).on(TASK.ID.eq(TASK_NOTE.TASK_ID))
			.where(TASK.PROJECT_ID.eq(projectId))
			.and(TASK_NOTE.TYPE.in(types.stream().map(NoteType::name).toList()))
			.orderBy(TASK_NOTE.CREATED_AT.desc(), TASK_NOTE.ID.desc())
			.limit(limit)
			.fetch(r -> new RecentTaskNote(r.get(TASK_NOTE.ID), r.get(TASK_NOTE.TASK_ID), r.get(TASK.TITLE),
				r.get(TASK_NOTE.AGENT_ID), NoteType.valueOf(r.get(TASK_NOTE.TYPE)), r.get(TASK_NOTE.BODY),
				r.get(TASK_NOTE.CREATED_AT)));
	}

	public List<RecentActivity> recentActivities(UUID projectId, int limit) {
		return dsl.selectFrom(ACTIVITY)
			.where(ACTIVITY.PROJECT_ID.eq(projectId))
			.orderBy(ACTIVITY.CREATED_AT.desc(), ACTIVITY.ID.desc())
			.limit(limit)
			.fetch(r -> new RecentActivity(r.getId(), r.getSubjectType(), r.getSubjectId(), r.getAction(),
				r.getAgentId(), JSON.readValue(r.getPayload().data(), PAYLOAD_TYPE), r.getCreatedAt()));
	}
}
