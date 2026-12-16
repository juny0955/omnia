package dev.junyoung.omnia.project.internal.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.ProjectDocumentVersionConflictException;
import dev.junyoung.omnia.project.document.ProjectDocumentView;
import dev.junyoung.omnia.project.document.ProjectDocumentWriteResult;
import dev.junyoung.omnia.project.document.ProjectDocumentWriter;
import dev.junyoung.omnia.project.document.UpdateProjectDocumentCommand;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.ProjectDocumentRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectDocumentWriteService implements ProjectDocumentWriter {

	private final ProjectDocumentRepository repository;
	private final ActivityRecorder activities;

	@Override
	public ProjectDocumentWriteResult create(CreateProjectDocumentCommand command) {
		if (!repository.projectExists(command.projectId())) {
			throw new ProjectNotFoundException(command.projectId());
		}
		UUID id = repository.insert(command);
		activities.record(command.projectId(), ActivitySubject.DOCUMENT, id, "CREATED", command.agentId(),
			Map.of("title", command.title(), "type", command.type().name()));
		return new ProjectDocumentWriteResult(id, 1, true);
	}

	@Override
	public ProjectDocumentWriteResult update(UpdateProjectDocumentCommand command) {
		ProjectDocumentView current = repository.find(command.id())
			.orElseThrow(() -> new ProjectDocumentNotFoundException(command.id()));
		if (current.version() != command.expectedVersion()) {
			throw new ProjectDocumentVersionConflictException(command.id(), command.expectedVersion());
		}

		String title = differs(command.title(), current.title());
		String body = differs(command.body(), current.body());
		var type = differs(command.type(), current.type());
		if (title == null && body == null && type == null) {
			return new ProjectDocumentWriteResult(current.id(), current.version(), false);
		}
		if (!repository.update(current.id(), current.version(), title, body, type)) {
			throw new ProjectDocumentVersionConflictException(current.id(), current.version());
		}
		repository.insertHistory(current);

		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("title", title != null ? title : current.title());
		if (body != null) {
			payload.put("body", true);
		}
		if (type != null) {
			payload.put("type", type.name());
		}
		activities.record(current.projectId(), ActivitySubject.DOCUMENT, current.id(), "UPDATED",
			command.agentId(), payload);
		return new ProjectDocumentWriteResult(current.id(), current.version() + 1, true);
	}

	private static <T> T differs(T requested, T current) {
		return requested != null && !requested.equals(current) ? requested : null;
	}
}
