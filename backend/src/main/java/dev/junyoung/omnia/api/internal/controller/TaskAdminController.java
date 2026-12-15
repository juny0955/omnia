package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.AddTaskNoteRequest;
import dev.junyoung.omnia.api.internal.controller.dto.CreateTaskRequest;
import dev.junyoung.omnia.api.internal.controller.dto.ProjectCreatedResponse;
import dev.junyoung.omnia.api.internal.controller.dto.TaskNoteResponse;
import dev.junyoung.omnia.api.internal.controller.dto.TaskResponse;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateTaskRequest;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateTaskResponse;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.note.AddTaskNoteCommand;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.note.TaskNoteReader;
import dev.junyoung.omnia.project.note.TaskNoteWriter;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.TaskListQuery;
import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskReader;
import dev.junyoung.omnia.project.task.TaskStatus;
import dev.junyoung.omnia.project.task.TaskWriteResult;
import dev.junyoung.omnia.project.task.TaskWriter;
import dev.junyoung.omnia.project.task.UpdateTaskCommand;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class TaskAdminController {

	private final ProjectReader projects;
	private final TaskReader tasks;
	private final TaskWriter taskWriter;
	private final TaskNoteReader notes;
	private final TaskNoteWriter noteWriter;

	@GetMapping("/projects/{projectId}/tasks")
	List<TaskResponse> list(@PathVariable UUID projectId, @RequestParam(required = false) String status) {
		TaskListQuery query = new TaskListQuery(projectId, toStatus(status), null);
		if (projects.get(projectId).isEmpty()) {
			throw new ProjectNotFoundException(projectId);
		}
		return tasks.list(query).stream().map(TaskResponse::from).toList();
	}

	@PostMapping("/projects/{projectId}/tasks")
	ResponseEntity<ProjectCreatedResponse> create(@PathVariable UUID projectId,
		@RequestBody CreateTaskRequest request) {
		UUID id = taskWriter.create(new CreateTaskCommand(projectId, request.parentId(), request.title(),
			request.description(), toPriority(request.priority()), null)).id();
		return ResponseEntity.status(HttpStatus.CREATED).body(new ProjectCreatedResponse(id));
	}

	@GetMapping("/tasks/{taskId}")
	TaskResponse get(@PathVariable UUID taskId) {
		return tasks.get(taskId).map(TaskResponse::from).orElseThrow(() -> new TaskNotFoundException(taskId));
	}

	@GetMapping("/tasks/{taskId}/children")
	List<TaskResponse> children(@PathVariable UUID taskId) {
		if (tasks.get(taskId).isEmpty()) {
			throw new TaskNotFoundException(taskId);
		}
		return tasks.children(taskId).stream().map(TaskResponse::from).toList();
	}

	@PutMapping("/tasks/{taskId}")
	UpdateTaskResponse update(@PathVariable UUID taskId, @RequestBody UpdateTaskRequest request) {
		if (request.expectedVersion() == null) {
			throw new IllegalArgumentException("expectedVersion must not be null");
		}
		TaskWriteResult result = taskWriter.update(new UpdateTaskCommand(taskId, request.expectedVersion(),
			request.title(), request.description(), toStatus(request.status()), toPriority(request.priority()),
			request.parentId(), Boolean.TRUE.equals(request.detachFromParent()), null));
		return new UpdateTaskResponse(result.version(), result.changed());
	}

	@GetMapping("/tasks/{taskId}/notes")
	List<TaskNoteResponse> listNotes(@PathVariable UUID taskId) {
		return notes.list(taskId).stream().map(TaskNoteResponse::from).toList();
	}

	@PostMapping("/tasks/{taskId}/notes")
	ResponseEntity<ProjectCreatedResponse> addNote(@PathVariable UUID taskId,
		@RequestBody AddTaskNoteRequest request) {
		UUID id = noteWriter.add(new AddTaskNoteCommand(taskId, null,
			EnumValues.parse(NoteType.class, request.type(), "note type"), request.body()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new ProjectCreatedResponse(id));
	}

	private static TaskStatus toStatus(String value) {
		return EnumValues.parse(TaskStatus.class, value, "task status");
	}

	private static TaskPriority toPriority(String value) {
		return EnumValues.parse(TaskPriority.class, value, "task priority");
	}
}
