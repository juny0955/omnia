package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.TASK;
import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.TASK_NOTE;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.project.note.AddTaskNoteCommand;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.note.TaskNoteView;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class TaskNoteRepository {

	private final DSLContext dsl;

	public Optional<UUID> findProjectId(UUID taskId) {
		return dsl.select(TASK.PROJECT_ID)
			.from(TASK)
			.where(TASK.ID.eq(taskId))
			.fetchOptional(TASK.PROJECT_ID);
	}

	public UUID insert(AddTaskNoteCommand command) {
		return dsl.insertInto(TASK_NOTE)
			.set(TASK_NOTE.TASK_ID, command.taskId())
			.set(TASK_NOTE.AGENT_ID, command.agentId())
			.set(TASK_NOTE.TYPE, command.type().name())
			.set(TASK_NOTE.BODY, command.body())
			.returning(TASK_NOTE.ID)
			.fetchSingle()
			.getId();
	}

	public List<TaskNoteView> list(UUID taskId) {
		return dsl.selectFrom(TASK_NOTE)
			.where(TASK_NOTE.TASK_ID.eq(taskId))
			.orderBy(TASK_NOTE.CREATED_AT.desc(), TASK_NOTE.ID.desc())
			.fetch(r -> new TaskNoteView(r.getId(), r.getTaskId(), r.getAgentId(),
				NoteType.valueOf(r.getType()), r.getBody(), r.getCreatedAt()));
	}
}
