package dev.junyoung.omnia.project.internal.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;
import dev.junyoung.omnia.project.document.ProjectDocumentView;
import dev.junyoung.omnia.project.internal.repository.ProjectDocumentRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectDocumentQueryService implements ProjectDocumentReader {

	private final ProjectDocumentRepository repository;

	@Override
	public Optional<ProjectDocumentView> get(UUID id) {
		return repository.find(id);
	}

	@Override
	public List<ProjectDocumentSummary> list(UUID projectId, DocumentType type) {
		return repository.list(projectId, type);
	}
}
