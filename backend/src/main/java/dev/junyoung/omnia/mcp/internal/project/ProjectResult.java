package dev.junyoung.omnia.mcp.internal.project;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProjectResult(UUID id, String name, String description, String goal, @Nullable String repositoryUrl,
	ProjectStatus status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	static ProjectResult from(ProjectView project) {
		return new ProjectResult(project.id(), project.name(), project.description(), project.goal(),
			project.repositoryUrl(), project.status(), project.createdAt(), project.updatedAt());
	}
}
