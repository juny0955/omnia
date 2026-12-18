package dev.junyoung.omnia.knowledge.internal.repository;

import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT_LINK;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.DOCUMENT_TAG;
import static dev.junyoung.omnia.knowledge.internal.persistence.jooq.Tables.TAG;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.OrderField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentLinkView;
import dev.junyoung.omnia.knowledge.read.DocumentListItem;
import dev.junyoung.omnia.knowledge.read.DocumentListQuery;
import dev.junyoung.omnia.knowledge.read.DocumentSummary;
import dev.junyoung.omnia.knowledge.read.KnowledgeGraph;
import dev.junyoung.omnia.knowledge.read.KnowledgeSearchQuery;
import dev.junyoung.omnia.knowledge.read.KnowledgeStats;
import dev.junyoung.omnia.knowledge.LinkDirection;
import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.read.TagCount;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class DocumentRepository {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {
	};

	// 검색 점수 가중치
	private static final int TITLE_WEIGHT = 3;
	private static final int SUMMARY_WEIGHT = 2;
	private static final int BODY_WEIGHT = 1;

	private final DSLContext dsl;

	public List<DocumentSummary> search(KnowledgeSearchQuery query) {
		Matching matching = matching(query.terms(), query.tag());
		var rows = dsl.select(DOCUMENT.ID, DOCUMENT.TITLE, DOCUMENT.SUMMARY, DOCUMENT.UPDATED_AT)
			.from(DOCUMENT)
			.where(matching.conditions())
			.orderBy(matching.order())
			.limit(query.limit())
			.fetch();

		Map<UUID, List<String>> tags = tagsOf(rows.getValues(DOCUMENT.ID));
		return rows.map(r -> new DocumentSummary(
			r.get(DOCUMENT.ID),
			r.get(DOCUMENT.TITLE),
			r.get(DOCUMENT.SUMMARY),
			tags.getOrDefault(r.get(DOCUMENT.ID), List.of()),
			r.get(DOCUMENT.UPDATED_AT)));
	}

	public List<DocumentListItem> list(DocumentListQuery query) {
		Matching matching = matching(query.terms(), query.tag());
		var rows = dsl.select(DOCUMENT.ID, DOCUMENT.TITLE, DOCUMENT.SUMMARY, DOCUMENT.VERSION, DOCUMENT.UPDATED_AT)
			.from(DOCUMENT)
			.where(matching.conditions())
			.orderBy(matching.order())
			.limit(query.limit())
			.offset(query.offset())
			.fetch();

		Map<UUID, List<String>> tags = tagsOf(rows.getValues(DOCUMENT.ID));
		return rows.map(r -> new DocumentListItem(
			r.get(DOCUMENT.ID),
			r.get(DOCUMENT.TITLE),
			r.get(DOCUMENT.SUMMARY),
			tags.getOrDefault(r.get(DOCUMENT.ID), List.of()),
			r.get(DOCUMENT.VERSION),
			r.get(DOCUMENT.UPDATED_AT)));
	}

	public KnowledgeGraph graph() {
		var rows = dsl.select(DOCUMENT.ID, DOCUMENT.TITLE, DOCUMENT.UPDATED_AT)
			.from(DOCUMENT)
			.orderBy(DOCUMENT.UPDATED_AT.desc(), DOCUMENT.ID.asc())
			.fetch();
		Map<UUID, List<String>> tags = tagsOf(rows.getValues(DOCUMENT.ID));
		var nodes = rows.map(r -> new KnowledgeGraph.Node(
			r.get(DOCUMENT.ID),
			r.get(DOCUMENT.TITLE),
			tags.getOrDefault(r.get(DOCUMENT.ID), List.of()),
			r.get(DOCUMENT.UPDATED_AT)));
		var links = dsl.select(DOCUMENT_LINK.FROM_ID, DOCUMENT_LINK.TO_ID, DOCUMENT_LINK.RELATION)
			.from(DOCUMENT_LINK)
			.fetch(r -> new KnowledgeGraph.Edge(r.value1(), r.value2(), LinkRelation.valueOf(r.value3())));
		return new KnowledgeGraph(nodes, links);
	}

	private Matching matching(List<String> terms, String tag) {
		List<Condition> conditions = new ArrayList<>();
		List<Field<Integer>> scores = new ArrayList<>();
		for (String term : terms) {
			Condition inTitle = DOCUMENT.TITLE.containsIgnoreCase(term);
			Condition inSummary = DOCUMENT.SUMMARY.containsIgnoreCase(term);
			Condition inBody = DOCUMENT.BODY.containsIgnoreCase(term);
			conditions.add(inTitle.or(inSummary).or(inBody));
			scores.add(DSL.when(inTitle, TITLE_WEIGHT).otherwise(0)
				.plus(DSL.when(inSummary, SUMMARY_WEIGHT).otherwise(0))
				.plus(DSL.when(inBody, BODY_WEIGHT).otherwise(0)));
		}
		if (tag != null) {
			conditions.add(DOCUMENT.ID.in(
				dsl.select(DOCUMENT_TAG.DOCUMENT_ID)
					.from(DOCUMENT_TAG)
					.join(TAG).on(TAG.ID.eq(DOCUMENT_TAG.TAG_ID))
					.where(TAG.NAME.eq(tag))));
		}

		List<OrderField<?>> order = new ArrayList<>();
		scores.stream().reduce(Field::plus).ifPresent(score -> order.add(score.desc()));
		order.add(DOCUMENT.UPDATED_AT.desc());
		order.add(DOCUMENT.ID.asc());
		return new Matching(conditions, order);
	}

	private record Matching(List<Condition> conditions, List<OrderField<?>> order) {
	}

	public Optional<DocumentDetail> find(UUID id) {
		return dsl.selectFrom(DOCUMENT)
			.where(DOCUMENT.ID.eq(id))
			.fetchOptional(r -> new DocumentDetail(
				r.getId(),
				r.getTitle(),
				r.getSummary(),
				r.getBody(),
				tagsOf(List.of(id)).getOrDefault(id, List.of()),
				JSON.readValue(r.getMetadata().data(), METADATA_TYPE),
				r.getVersion(),
				r.getCreatedAt(),
				r.getUpdatedAt(),
				linksOf(id)));
	}

	public KnowledgeStats stats(OffsetDateTime recentSince) {
		return new KnowledgeStats(
			dsl.fetchCount(DOCUMENT),
			dsl.fetchCount(dsl.selectDistinct(DOCUMENT_TAG.TAG_ID).from(DOCUMENT_TAG)),
			dsl.fetchCount(DOCUMENT, DOCUMENT.UPDATED_AT.ge(recentSince)));
	}

	public List<TagCount> listTags() {
		return dsl.select(TAG.ID, TAG.NAME, DSL.count())
			.from(TAG)
			.join(DOCUMENT_TAG).on(DOCUMENT_TAG.TAG_ID.eq(TAG.ID))
			.groupBy(TAG.ID, TAG.NAME)
			.orderBy(TAG.NAME)
			.fetch(r -> new TagCount(r.value1(), r.value2(), r.value3()));
	}

	private Map<UUID, List<String>> tagsOf(Collection<UUID> documentIds) {
		Map<UUID, List<String>> result = new LinkedHashMap<>();
		dsl.select(DOCUMENT_TAG.DOCUMENT_ID, TAG.NAME)
			.from(DOCUMENT_TAG)
			.join(TAG).on(TAG.ID.eq(DOCUMENT_TAG.TAG_ID))
			.where(DOCUMENT_TAG.DOCUMENT_ID.in(documentIds))
			.orderBy(TAG.NAME)
			.forEach(r -> result.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
		return result;
	}

	private List<DocumentLinkView> linksOf(UUID id) {
		List<DocumentLinkView> links = new ArrayList<>();
		dsl.select(DOCUMENT_LINK.TO_ID, DOCUMENT.TITLE, DOCUMENT_LINK.RELATION)
			.from(DOCUMENT_LINK)
			.join(DOCUMENT).on(DOCUMENT.ID.eq(DOCUMENT_LINK.TO_ID))
			.where(DOCUMENT_LINK.FROM_ID.eq(id))
			.forEach(r -> links.add(linkView(r.value1(), r.value2(), r.value3(), LinkDirection.OUTGOING)));
		dsl.select(DOCUMENT_LINK.FROM_ID, DOCUMENT.TITLE, DOCUMENT_LINK.RELATION)
			.from(DOCUMENT_LINK)
			.join(DOCUMENT).on(DOCUMENT.ID.eq(DOCUMENT_LINK.FROM_ID))
			.where(DOCUMENT_LINK.TO_ID.eq(id))
			.forEach(r -> links.add(linkView(r.value1(), r.value2(), r.value3(), LinkDirection.INCOMING)));
		return links;
	}

	private static DocumentLinkView linkView(UUID otherId, String title, String relation, LinkDirection direction) {
		LinkRelation linkRelation = LinkRelation.valueOf(relation);
		LinkDirection effective = linkRelation == LinkRelation.RELATED ? LinkDirection.MUTUAL : direction;
		return new DocumentLinkView(otherId, title, linkRelation, effective);
	}
}
