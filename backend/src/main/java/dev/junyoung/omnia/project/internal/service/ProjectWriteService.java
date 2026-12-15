package dev.junyoung.omnia.project.internal.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.core.ProjectWriteResult;
import dev.junyoung.omnia.project.core.ProjectWriter;
import dev.junyoung.omnia.project.core.UpdateProjectCommand;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectWriteService implements ProjectWriter {

	private final ProjectRepository repository;
	private final ActivityRecorder activities;

	@Override
	public ProjectWriteResult create(CreateProjectCommand command) {
		UUID id = repository.insert(command);
		activities.record(id, ActivitySubject.PROJECT, id, "CREATED", null, Map.of("name", command.name()));
		return new ProjectWriteResult(id, true);
	}

	@Override
	public ProjectWriteResult update(UpdateProjectCommand command) {
		ProjectView current = repository.find(command.id())
			.orElseThrow(() -> new ProjectNotFoundException(command.id()));

		String name = differs(command.name(), current.name());
		String description = differs(command.description(), current.description());
		String goal = differs(command.goal(), current.goal());
		String repositoryUrl = differs(command.repositoryUrl(), current.repositoryUrl());
		boolean clearUrl = command.clearRepositoryUrl() && current.repositoryUrl() != null;
		var status = differs(command.status(), current.status());

		if (name == null && description == null && goal == null && repositoryUrl == null && !clearUrl
			&& status == null) {
			return new ProjectWriteResult(current.id(), false);
		}
		repository.update(current.id(), name, description, goal, repositoryUrl, clearUrl, status);

		if (status != null) {
			activities.record(current.id(), ActivitySubject.PROJECT, current.id(), "STATUS_CHANGED",
				command.agentId(), Map.of("from", current.status().name(), "to", status.name()));
		}
		if (name != null || description != null || goal != null || repositoryUrl != null || clearUrl) {
			Map<String, Object> payload = new LinkedHashMap<>();
			if (name != null) {
				payload.put("name", name);
			}
			if (description != null) {
				payload.put("description", true);
			}
			if (goal != null) {
				payload.put("goal", true);
			}
			if (repositoryUrl != null || clearUrl) {
				payload.put("repositoryUrl", true);
			}
			activities.record(current.id(), ActivitySubject.PROJECT, current.id(), "UPDATED",
				command.agentId(), payload);
		}
		return new ProjectWriteResult(current.id(), true);
	}

	private static <T> T differs(T requested, T current) {
		return requested != null && !requested.equals(current) ? requested : null;
	}
}
