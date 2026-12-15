package dev.junyoung.omnia.knowledge.internal.repository;

import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT_LINK;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT_TAG;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.TAG;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.TagNotFoundException;
import dev.junyoung.omnia.knowledge.write.CreateDocumentCommand;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class DocumentWriteRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DSLContext dsl;

	public record Snapshot(String title, String summary, String body, JsonNode metadata, Set<Integer> tagIds) {
	}

	public UUID insert(CreateDocumentCommand command, List<Integer> tagIds) {
		UUID id = dsl.insertInto(DOCUMENT)
			.set(DOCUMENT.TITLE, command.title())
			.set(DOCUMENT.SUMMARY, command.summary())
			.set(DOCUMENT.BODY, command.body())
			.set(DOCUMENT.METADATA, jsonb(command.metadata()))
			.returning(DOCUMENT.ID)
			.fetchSingle()
			.getId();
		replaceTags(id, tagIds);
		return id;
	}

	public Optional<Snapshot> findSnapshot(UUID id) {
		return dsl.select(DOCUMENT.TITLE, DOCUMENT.SUMMARY, DOCUMENT.BODY, DOCUMENT.METADATA)
			.from(DOCUMENT)
			.where(DOCUMENT.ID.eq(id))
			.fetchOptional(r -> new Snapshot(
				r.get(DOCUMENT.TITLE),
				r.get(DOCUMENT.SUMMARY),
				r.get(DOCUMENT.BODY),
				JSON.readTree(r.get(DOCUMENT.METADATA).data()),
				Set.copyOf(tagIdsOf(id))));
	}

	public void update(UUID id, String title, String summary, String body, Map<String, Object> metadata) {
		Map<Field<?>, Object> values = new HashMap<>();
		if (title != null) {
			values.put(DOCUMENT.TITLE, title);
		}
		if (summary != null) {
			values.put(DOCUMENT.SUMMARY, summary);
		}
		if (body != null) {
			values.put(DOCUMENT.BODY, body);
		}
		if (metadata != null) {
			values.put(DOCUMENT.METADATA, jsonb(metadata));
		}
		dsl.update(DOCUMENT)
			.set(values)
			.set(DOCUMENT.VERSION, DOCUMENT.VERSION.plus(1))
			.set(DOCUMENT.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(DOCUMENT.ID.eq(id))
			.execute();
	}

	public void replaceTags(UUID documentId, List<Integer> tagIds) {
		requireTagsExist(tagIds);
		dsl.deleteFrom(DOCUMENT_TAG).where(DOCUMENT_TAG.DOCUMENT_ID.eq(documentId)).execute();
		for (Integer tagId : tagIds) {
			dsl.insertInto(DOCUMENT_TAG)
				.set(DOCUMENT_TAG.DOCUMENT_ID, documentId)
				.set(DOCUMENT_TAG.TAG_ID, tagId)
				.execute();
		}
	}

	public List<Integer> ensureTags(List<String> names) {
		if (names.isEmpty()) {
			return List.of();
		}
		for (String name : names) {
			dsl.insertInto(TAG).set(TAG.NAME, name).onConflictDoNothing().execute();
		}
		return dsl.select(TAG.ID).from(TAG).where(TAG.NAME.in(names)).fetch(TAG.ID);
	}

	private void requireTagsExist(List<Integer> tagIds) {
		if (tagIds.isEmpty()) {
			return;
		}
		Set<Integer> found = Set.copyOf(dsl.select(TAG.ID).from(TAG).where(TAG.ID.in(tagIds)).fetch(TAG.ID));
		for (Integer tagId : tagIds) {
			if (!found.contains(tagId)) {
				throw new TagNotFoundException(tagId);
			}
		}
	}

	public boolean exists(UUID id) {
		return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(id));
	}

	public boolean insertLink(UUID fromId, UUID toId, LinkRelation relation) {
		return dsl.insertInto(DOCUMENT_LINK)
			.set(DOCUMENT_LINK.FROM_ID, linkFrom(fromId, toId, relation))
			.set(DOCUMENT_LINK.TO_ID, linkTo(fromId, toId, relation))
			.set(DOCUMENT_LINK.RELATION, relation.name())
			.onConflictDoNothing()
			.execute() > 0;
	}

	public boolean deleteLink(UUID fromId, UUID toId, LinkRelation relation) {
		return dsl.deleteFrom(DOCUMENT_LINK)
			.where(DOCUMENT_LINK.FROM_ID.eq(linkFrom(fromId, toId, relation)))
			.and(DOCUMENT_LINK.TO_ID.eq(linkTo(fromId, toId, relation)))
			.and(DOCUMENT_LINK.RELATION.eq(relation.name()))
			.execute() > 0;
	}

	private List<Integer> tagIdsOf(UUID documentId) {
		return dsl.select(DOCUMENT_TAG.TAG_ID)
			.from(DOCUMENT_TAG)
			.where(DOCUMENT_TAG.DOCUMENT_ID.eq(documentId))
			.fetch(DOCUMENT_TAG.TAG_ID);
	}

	// RELATED는 from_id < to_id만 저장하므로 순서를 DB 비교(LEAST/GREATEST)로 정한다
	private static Field<UUID> linkFrom(UUID fromId, UUID toId, LinkRelation relation) {
		return relation == LinkRelation.RELATED
			? DSL.field("least({0}, {1})", UUID.class, DSL.val(fromId), DSL.val(toId))
			: DSL.val(fromId);
	}

	private static Field<UUID> linkTo(UUID fromId, UUID toId, LinkRelation relation) {
		return relation == LinkRelation.RELATED
			? DSL.field("greatest({0}, {1})", UUID.class, DSL.val(fromId), DSL.val(toId))
			: DSL.val(toId);
	}

	private static JSONB jsonb(Map<String, Object> metadata) {
		return JSONB.valueOf(JSON.writeValueAsString(metadata));
	}

	public static JsonNode toTree(Map<String, Object> metadata) {
		return JSON.valueToTree(metadata);
	}
}
