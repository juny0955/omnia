package dev.junyoung.omnia.project.core;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProjectView(UUID id, String name, String description, String goal, String repositoryUrl,
	ProjectStatus status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
