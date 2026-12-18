package dev.junyoung.omnia.project.internal.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.core.TaskCounts;
import dev.junyoung.omnia.project.internal.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectQueryService implements ProjectReader {

	private final ProjectRepository repository;

	@Override
	public Optional<ProjectView> get(UUID id) {
		return repository.find(id);
	}

	@Override
	public List<ProjectView> list(ProjectStatus status) {
		return repository.list(status);
	}

	@Override
	public Map<UUID, TaskCounts> taskCounts() {
		return repository.taskCounts();
	}
}
