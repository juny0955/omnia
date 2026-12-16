package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.PROJECT_;
import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.TASK;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.project.internal.persistence.jooq.tables.records.TaskRecord;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.TaskListQuery;
import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;
import dev.junyoung.omnia.project.task.TaskView;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class TaskRepository {

	static final Field<Integer> PRIORITY_RANK = DSL.case_(TASK.PRIORITY)
		.when("URGENT", 0).when("HIGH", 1).when("MEDIUM", 2).else_(3);

	private final DSLContext dsl;

	public boolean projectExists(UUID projectId) {
		return dsl.fetchExists(PROJECT_, PROJECT_.ID.eq(projectId));
	}

	public UUID insert(CreateTaskCommand command) {
		return dsl.insertInto(TASK)
			.set(TASK.PROJECT_ID, command.projectId())
			.set(TASK.PARENT_ID, command.parentId())
			.set(TASK.TITLE, command.title())
			.set(TASK.DESCRIPTION, command.description())
			.set(TASK.PRIORITY, command.priority().name())
			.set(TASK.CREATED_BY_AGENT_ID, command.agentId())
			.returning(TASK.ID)
			.fetchSingle()
			.getId();
	}

	public Optional<TaskView> find(UUID id) {
		return dsl.selectFrom(TASK).where(TASK.ID.eq(id)).fetchOptional(TaskRepository::toView);
	}

	public Optional<UUID> findParentId(UUID id) {
		return dsl.select(TASK.PARENT_ID).from(TASK).where(TASK.ID.eq(id)).fetchOptional(TASK.PARENT_ID);
	}

	/** version이 맞을 때만 갱신하고 version을 올린다. 맞지 않으면 false이다. */
	public boolean update(UUID id, int expectedVersion, String title, String description, TaskStatus status,
		TaskPriority priority, UUID parentId, boolean detachFromParent) {
		Map<Field<?>, Object> values = new HashMap<>();
		if (title != null) {
			values.put(TASK.TITLE, title);
		}
		if (description != null) {
			values.put(TASK.DESCRIPTION, description);
		}
		if (status != null) {
			values.put(TASK.STATUS, status.name());
		}
		if (priority != null) {
			values.put(TASK.PRIORITY, priority.name());
		}
		if (parentId != null) {
			values.put(TASK.PARENT_ID, parentId);
		} else if (detachFromParent) {
			values.put(TASK.PARENT_ID, null);
		}
		return dsl.update(TASK)
			.set(values)
			.set(TASK.VERSION, TASK.VERSION.plus(1))
			.set(TASK.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(TASK.ID.eq(id).and(TASK.VERSION.eq(expectedVersion)))
			.execute() == 1;
	}

	public List<TaskView> list(TaskListQuery query) {
		Condition where = TASK.PROJECT_ID.eq(query.projectId());
		if (query.status() != null) {
			where = where.and(TASK.STATUS.eq(query.status().name()));
		}
		if (query.parentId() != null) {
			where = where.and(TASK.PARENT_ID.eq(query.parentId()));
		}
		return dsl.selectFrom(TASK)
			.where(where)
			.orderBy(PRIORITY_RANK, TASK.CREATED_AT, TASK.ID)
			.fetch(TaskRepository::toView);
	}

	public List<TaskView> children(UUID parentId) {
		return dsl.selectFrom(TASK)
			.where(TASK.PARENT_ID.eq(parentId))
			.orderBy(TASK.CREATED_AT, TASK.ID)
			.fetch(TaskRepository::toView);
	}

	private static TaskView toView(TaskRecord r) {
		return new TaskView(r.getId(), r.getProjectId(), r.getParentId(), r.getTitle(), r.getDescription(),
			TaskStatus.valueOf(r.getStatus()), TaskPriority.valueOf(r.getPriority()), r.getCreatedByAgentId(),
			r.getVersion(), r.getCreatedAt(), r.getUpdatedAt());
	}
}
