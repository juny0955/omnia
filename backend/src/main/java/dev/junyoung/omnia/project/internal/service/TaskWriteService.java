package dev.junyoung.omnia.project.internal.service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.TaskRepository;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.InvalidTaskException;
import dev.junyoung.omnia.project.task.TaskVersionConflictException;
import dev.junyoung.omnia.project.task.TaskView;
import dev.junyoung.omnia.project.task.TaskWriteResult;
import dev.junyoung.omnia.project.task.TaskWriter;
import dev.junyoung.omnia.project.task.UpdateTaskCommand;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class TaskWriteService implements TaskWriter {

	private final TaskRepository repository;
	private final ActivityRecorder activities;

	@Override
	public TaskWriteResult create(CreateTaskCommand command) {
		if (!repository.projectExists(command.projectId())) {
			throw new ProjectNotFoundException(command.projectId());
		}
		if (command.parentId() != null) {
			requireParentInProject(command.parentId(), command.projectId());
		}
		UUID id = repository.insert(command);
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("title", command.title());
		if (command.parentId() != null) {
			payload.put("parentId", command.parentId().toString());
		}
		activities.record(command.projectId(), ActivitySubject.TASK, id, "CREATED", command.agentId(), payload);
		return new TaskWriteResult(id, 1, true);
	}

	@Override
	public TaskWriteResult update(UpdateTaskCommand command) {
		TaskView current = repository.find(command.id()).orElseThrow(() -> new TaskNotFoundException(command.id()));
		if (current.version() != command.expectedVersion()) {
			throw new TaskVersionConflictException(command.id(), command.expectedVersion());
		}

		String title = differs(command.title(), current.title());
		String description = differs(command.description(), current.description());
		var priority = differs(command.priority(), current.priority());
		var status = differs(command.status(), current.status());
		if (status != null && !current.status().canChangeTo(status)) {
			throw new InvalidTaskException("cannot change status from " + current.status() + " to " + status);
		}
		UUID parentId = differs(command.parentId(), current.parentId());
		boolean detach = command.detachFromParent() && current.parentId() != null;
		if (parentId != null) {
			requireParentInProject(parentId, current.projectId());
			requireNoCycle(current.id(), parentId);
		}

		if (title == null && description == null && priority == null && status == null
			&& parentId == null && !detach) {
			return new TaskWriteResult(current.id(), current.version(), false);
		}
		if (!repository.update(current.id(), current.version(), title, description, status, priority,
			parentId, detach)) {
			throw new TaskVersionConflictException(current.id(), current.version());
		}

		if (status != null) {
			activities.record(current.projectId(), ActivitySubject.TASK, current.id(), "STATUS_CHANGED",
				command.agentId(), Map.of("from", current.status().name(), "to", status.name()));
		}
		if (title != null || description != null || priority != null || parentId != null || detach) {
			Map<String, Object> payload = new LinkedHashMap<>();
			if (title != null) {
				payload.put("title", title);
			}
			if (description != null) {
				payload.put("description", true);
			}
			if (priority != null) {
				payload.put("priority", priority.name());
			}
			if (parentId != null) {
				payload.put("parentId", parentId.toString());
			}
			if (detach) {
				payload.put("detached", true);
			}
			activities.record(current.projectId(), ActivitySubject.TASK, current.id(), "UPDATED",
				command.agentId(), payload);
		}
		return new TaskWriteResult(current.id(), current.version() + 1, true);
	}

	private void requireParentInProject(UUID parentId, UUID projectId) {
		TaskView parent = repository.find(parentId).orElseThrow(() -> new TaskNotFoundException(parentId));
		if (!parent.projectId().equals(projectId)) {
			throw new InvalidTaskException("parent task belongs to another project: " + parentId);
		}
	}

	/** 새 상위 작업에서 위로 올라가며 이 작업을 만나면 순환이다. */
	private void requireNoCycle(UUID taskId, UUID newParentId) {
		Set<UUID> visited = new HashSet<>();
		UUID cursor = newParentId;
		while (cursor != null && visited.add(cursor)) {
			if (cursor.equals(taskId)) {
				throw new InvalidTaskException("parent would create a cycle: " + newParentId);
			}
			cursor = repository.findParentId(cursor).orElse(null);
		}
	}

	private static <T> T differs(T requested, T current) {
		return requested != null && !requested.equals(current) ? requested : null;
	}
}
