package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.PROJECT_;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.project.core.CreateProjectCommand;
import dev.junyoung.omnia.project.core.ProjectStatus;
import dev.junyoung.omnia.project.core.ProjectView;
import dev.junyoung.omnia.project.internal.persistence.jooq.tables.records.ProjectRecord;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProjectRepository {

	private final DSLContext dsl;

	public UUID insert(CreateProjectCommand command) {
		return dsl.insertInto(PROJECT_)
			.set(PROJECT_.NAME, command.name())
			.set(PROJECT_.DESCRIPTION, command.description())
			.set(PROJECT_.GOAL, command.goal())
			.set(PROJECT_.REPOSITORY_URL, command.repositoryUrl())
			.returning(PROJECT_.ID)
			.fetchSingle()
			.getId();
	}

	public Optional<ProjectView> find(UUID id) {
		return dsl.selectFrom(PROJECT_).where(PROJECT_.ID.eq(id)).fetchOptional(ProjectRepository::toView);
	}

	public List<ProjectView> list(ProjectStatus status) {
		return dsl.selectFrom(PROJECT_)
			.where(status == null ? DSL.noCondition() : PROJECT_.STATUS.eq(status.name()))
			.orderBy(PROJECT_.CREATED_AT.desc(), PROJECT_.ID)
			.fetch(ProjectRepository::toView);
	}

	public void update(UUID id, String name, String description, String goal, String repositoryUrl,
		boolean clearRepositoryUrl, ProjectStatus status) {
		Map<Field<?>, Object> values = new HashMap<>();
		if (name != null) {
			values.put(PROJECT_.NAME, name);
		}
		if (description != null) {
			values.put(PROJECT_.DESCRIPTION, description);
		}
		if (goal != null) {
			values.put(PROJECT_.GOAL, goal);
		}
		if (repositoryUrl != null) {
			values.put(PROJECT_.REPOSITORY_URL, repositoryUrl);
		} else if (clearRepositoryUrl) {
			values.put(PROJECT_.REPOSITORY_URL, null);
		}
		if (status != null) {
			values.put(PROJECT_.STATUS, status.name());
		}
		dsl.update(PROJECT_)
			.set(values)
			.set(PROJECT_.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(PROJECT_.ID.eq(id))
			.execute();
	}

	private static ProjectView toView(ProjectRecord r) {
		return new ProjectView(r.getId(), r.getName(), r.getDescription(), r.getGoal(), r.getRepositoryUrl(),
			ProjectStatus.valueOf(r.getStatus()), r.getCreatedAt(), r.getUpdatedAt());
	}
}
