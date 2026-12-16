package dev.junyoung.omnia.project.internal.repository;

import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.DOCUMENT;
import static dev.junyoung.omnia.project.internal.persistence.jooq.Tables.DOCUMENT_HISTORY;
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

import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;
import dev.junyoung.omnia.project.document.ProjectDocumentView;
import dev.junyoung.omnia.project.internal.persistence.jooq.tables.records.DocumentRecord;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProjectDocumentRepository {

	private final DSLContext dsl;

	public boolean projectExists(UUID projectId) {
		return dsl.fetchExists(PROJECT_, PROJECT_.ID.eq(projectId));
	}

	public UUID insert(CreateProjectDocumentCommand command) {
		return dsl.insertInto(DOCUMENT)
			.set(DOCUMENT.PROJECT_ID, command.projectId())
			.set(DOCUMENT.TITLE, command.title())
			.set(DOCUMENT.BODY, command.body())
			.set(DOCUMENT.TYPE, command.type().name())
			.returning(DOCUMENT.ID)
			.fetchSingle()
			.getId();
	}

	public Optional<ProjectDocumentView> find(UUID id) {
		return dsl.selectFrom(DOCUMENT).where(DOCUMENT.ID.eq(id)).fetchOptional(ProjectDocumentRepository::toView);
	}

	public List<ProjectDocumentSummary> list(UUID projectId, DocumentType type) {
		return dsl.select(DOCUMENT.ID, DOCUMENT.PROJECT_ID, DOCUMENT.TITLE, DOCUMENT.TYPE, DOCUMENT.VERSION,
				DOCUMENT.UPDATED_AT)
			.from(DOCUMENT)
			.where(DOCUMENT.PROJECT_ID.eq(projectId))
			.and(type == null ? DSL.noCondition() : DOCUMENT.TYPE.eq(type.name()))
			.orderBy(DOCUMENT.UPDATED_AT.desc(), DOCUMENT.ID)
			.fetch(r -> new ProjectDocumentSummary(r.get(DOCUMENT.ID), r.get(DOCUMENT.PROJECT_ID),
				r.get(DOCUMENT.TITLE), DocumentType.valueOf(r.get(DOCUMENT.TYPE)), r.get(DOCUMENT.VERSION),
				r.get(DOCUMENT.UPDATED_AT)));
	}

	/** version이 맞을 때만 갱신하고 version을 올린다. 맞지 않으면 false이다. */
	public boolean update(UUID id, int expectedVersion, String title, String body, DocumentType type) {
		Map<Field<?>, Object> values = new HashMap<>();
		if (title != null) {
			values.put(DOCUMENT.TITLE, title);
		}
		if (body != null) {
			values.put(DOCUMENT.BODY, body);
		}
		if (type != null) {
			values.put(DOCUMENT.TYPE, type.name());
		}
		return dsl.update(DOCUMENT)
			.set(values)
			.set(DOCUMENT.VERSION, DOCUMENT.VERSION.plus(1))
			.set(DOCUMENT.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(DOCUMENT.ID.eq(id).and(DOCUMENT.VERSION.eq(expectedVersion)))
			.execute() == 1;
	}

	public void insertHistory(ProjectDocumentView document) {
		dsl.insertInto(DOCUMENT_HISTORY)
			.set(DOCUMENT_HISTORY.DOCUMENT_ID, document.id())
			.set(DOCUMENT_HISTORY.VERSION, document.version())
			.set(DOCUMENT_HISTORY.TITLE, document.title())
			.set(DOCUMENT_HISTORY.BODY, document.body())
			.set(DOCUMENT_HISTORY.TYPE, document.type().name())
			.execute();
	}

	private static ProjectDocumentView toView(DocumentRecord r) {
		return new ProjectDocumentView(r.getId(), r.getProjectId(), r.getTitle(), r.getBody(),
			DocumentType.valueOf(r.getType()), r.getVersion(), r.getCreatedAt(), r.getUpdatedAt());
	}
}
