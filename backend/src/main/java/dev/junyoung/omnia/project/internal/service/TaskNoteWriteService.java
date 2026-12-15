package dev.junyoung.omnia.project.internal.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.TaskNoteRepository;
import dev.junyoung.omnia.project.note.AddTaskNoteCommand;
import dev.junyoung.omnia.project.note.TaskNoteWriter;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class TaskNoteWriteService implements TaskNoteWriter {

	private final TaskNoteRepository repository;
	private final ActivityRecorder activities;

	@Override
	public UUID add(AddTaskNoteCommand command) {
		UUID projectId = repository.findProjectId(command.taskId())
			.orElseThrow(() -> new TaskNotFoundException(command.taskId()));
		UUID id = repository.insert(command);
		activities.record(projectId, ActivitySubject.TASK_NOTE, id, "CREATED", command.agentId(),
			Map.of("taskId", command.taskId().toString(), "type", command.type().name()));
		return id;
	}
}
