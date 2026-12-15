package dev.junyoung.omnia.project.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.internal.repository.TaskNoteRepository;
import dev.junyoung.omnia.project.note.TaskNoteReader;
import dev.junyoung.omnia.project.note.TaskNoteView;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskNoteQueryService implements TaskNoteReader {

	private final TaskNoteRepository repository;

	@Override
	public List<TaskNoteView> list(UUID taskId) {
		if (repository.findProjectId(taskId).isEmpty()) {
			throw new TaskNotFoundException(taskId);
		}
		return repository.list(taskId);
	}
}
