package dev.junyoung.omnia.project.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.context.ProjectContext;
import dev.junyoung.omnia.project.context.ProjectContextReader;
import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.internal.repository.ProjectContextRepository;
import dev.junyoung.omnia.project.internal.repository.ProjectDocumentRepository;
import dev.junyoung.omnia.project.internal.repository.ProjectRepository;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.task.TaskStatus;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectContextQueryService implements ProjectContextReader {

	private static final int RECENT_NOTE_LIMIT = 10;
	private static final int RECENT_ACTIVITY_LIMIT = 20;
	private static final List<TaskStatus> ACTIVE_STATUSES =
		List.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.BLOCKED);
	private static final List<NoteType> NOTE_TYPES = List.of(NoteType.HANDOFF, NoteType.BLOCKER);

	private final ProjectRepository projects;
	private final ProjectDocumentRepository documents;
	private final ProjectContextRepository contexts;

	@Override
	public ProjectContext get(UUID projectId) {
		ProjectView project = projects.find(projectId)
			.orElseThrow(() -> new ProjectNotFoundException(projectId));
		return new ProjectContext(
			project,
			documents.list(projectId, null),
			contexts.tasks(projectId, ACTIVE_STATUSES),
			contexts.recentNotes(projectId, NOTE_TYPES, RECENT_NOTE_LIMIT),
			contexts.recentActivities(projectId, RECENT_ACTIVITY_LIMIT));
	}
}
