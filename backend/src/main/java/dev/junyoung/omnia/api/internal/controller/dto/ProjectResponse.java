package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;

public record ProjectResponse(UUID id, String name, String description, String goal, String repositoryUrl,
	ProjectStatus status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static ProjectResponse from(ProjectView p) {
		return new ProjectResponse(p.id(), p.name(), p.description(), p.goal(), p.repositoryUrl(), p.status(),
			p.createdAt(), p.updatedAt());
	}
}
