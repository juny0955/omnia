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

import dev.junyoung.omnia.api.internal.controller.dto.CreateProjectRequest;
import dev.junyoung.omnia.api.internal.controller.dto.ProjectCreatedResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ProjectDocumentDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ProjectDocumentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ProjectResponse;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateProjectRequest;
import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectWriter;
import dev.junyoung.omnia.project.core.TaskCounts;
import dev.junyoung.omnia.project.core.UpdateProjectCommand;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class ProjectAdminController {

	private final ProjectReader projects;
	private final ProjectWriter projectWriter;
	private final ProjectDocumentReader documents;

	@GetMapping("/projects")
	List<ProjectResponse> list(@RequestParam(required = false) String status) {
		var counts = projects.taskCounts();
		return projects.list(EnumValues.parse(ProjectStatus.class, status, "project status")).stream()
			.map(p -> ProjectResponse.from(p, counts.getOrDefault(p.id(), TaskCounts.EMPTY))).toList();
	}

	@GetMapping("/projects/{projectId}")
	ProjectResponse get(@PathVariable UUID projectId) {
		var counts = projects.taskCounts();
		return projects.get(projectId).map(p -> ProjectResponse.from(p, counts.getOrDefault(p.id(), TaskCounts.EMPTY)))
			.orElseThrow(() -> new ProjectNotFoundException(projectId));
	}

	@PostMapping("/projects")
	ResponseEntity<ProjectCreatedResponse> create(@RequestBody CreateProjectRequest request) {
		UUID id = projectWriter.create(new CreateProjectCommand(request.name(), request.description(),
			request.goal(), request.repositoryUrl())).id();
		return ResponseEntity.status(HttpStatus.CREATED).body(new ProjectCreatedResponse(id));
	}

	@PutMapping("/projects/{projectId}")
	ResponseEntity<Void> update(@PathVariable UUID projectId, @RequestBody UpdateProjectRequest request) {
		projectWriter.update(new UpdateProjectCommand(projectId, request.name(), request.description(),
			request.goal(), request.repositoryUrl(), Boolean.TRUE.equals(request.clearRepositoryUrl()),
			EnumValues.parse(ProjectStatus.class, request.status(), "project status"), null));
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/projects/{projectId}/documents")
	List<ProjectDocumentResponse> listDocuments(@PathVariable UUID projectId,
		@RequestParam(required = false) String type) {
		DocumentType documentType = EnumValues.parse(DocumentType.class, type, "document type");
		if (projects.get(projectId).isEmpty()) {
			throw new ProjectNotFoundException(projectId);
		}
		return documents.list(projectId, documentType).stream().map(ProjectDocumentResponse::from).toList();
	}

	@GetMapping("/project-documents/{documentId}")
	ProjectDocumentDetailResponse getDocument(@PathVariable UUID documentId) {
		return documents.get(documentId).map(ProjectDocumentDetailResponse::from)
			.orElseThrow(() -> new ProjectDocumentNotFoundException(documentId));
	}
}
