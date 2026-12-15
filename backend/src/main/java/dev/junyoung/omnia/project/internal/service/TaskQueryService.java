package dev.junyoung.omnia.project.internal.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.internal.repository.TaskRepository;
import dev.junyoung.omnia.project.task.TaskListQuery;
import dev.junyoung.omnia.project.task.TaskReader;
import dev.junyoung.omnia.project.task.TaskView;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskQueryService implements TaskReader {

	private final TaskRepository repository;

	@Override
	public Optional<TaskView> get(UUID id) {
		return repository.find(id);
	}

	@Override
	public List<TaskView> list(TaskListQuery query) {
		return repository.list(query);
	}

	@Override
	public List<TaskView> children(UUID parentId) {
		return repository.children(parentId);
	}
}
