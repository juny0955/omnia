package dev.junyoung.omnia.knowledge.read;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.knowledge.LinkDirection;
import dev.junyoung.omnia.knowledge.LinkRelation;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("지식 읽기")
class KnowledgeReaderTests {

	private static final OffsetDateTime BASE = OffsetDateTime.parse("2026-12-01T00:00:00Z");

	@Autowired
	KnowledgeReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("제목·요약·본문 어디에 있어도 검색된다")
	void matchesTitleSummaryOrBody() {
		UUID byTitle = document("Kafka 정리", "요약", "본문", 1);
		UUID bySummary = document("제목", "kafka 요약", "본문", 2);
		UUID byBody = document("제목2", "요약2", "본문에 KAFKA 가 있다", 3);
		document("무관", "무관", "무관", 4);

		assertThat(reader.search(KnowledgeSearchQuery.of("kafka", null, null)))
			.extracting(DocumentSummary::id)
			.containsExactlyInAnyOrder(byTitle, bySummary, byBody);
	}

	@Test
	@DisplayName("모든 단어가 있어야 검색된다")
	void requiresAllTerms() {
		UUID both = document("스프링 부트", "요약", "본문", 1);
		document("스프링", "요약", "본문", 2);

		assertThat(reader.search(KnowledgeSearchQuery.of("스프링 부트", null, null)))
			.extracting(DocumentSummary::id)
			.containsExactly(both);
	}

	@Test
	@DisplayName("제목 일치가 요약·본문 일치보다 먼저 나온다")
	void ranksTitleAboveSummaryAboveBody() {
		UUID body = document("a", "b", "redis", 3);
		UUID summary = document("a", "redis", "c", 2);
		UUID title = document("redis", "b", "c", 1);

		assertThat(reader.search(KnowledgeSearchQuery.of("redis", null, null)))
			.extracting(DocumentSummary::id)
			.containsExactly(title, summary, body);
	}

	@Test
	@DisplayName("점수가 같으면 최근 수정한 문서가 먼저 나온다")
	void ordersByRecencyWhenScoresTie() {
		UUID older = document("redis", "b", "c", 1);
		UUID newer = document("redis", "b", "c", 5);

		assertThat(reader.search(KnowledgeSearchQuery.of("redis", null, null)))
			.extracting(DocumentSummary::id)
			.containsExactly(newer, older);
	}

	@Test
	@DisplayName("검색어의 와일드카드 문자는 문자 그대로 찾는다")
	void treatsWildcardsLiterally() {
		UUID literal = document("진행률 100%", "요약", "본문", 1);
		document("진행률 1000", "요약", "본문", 2);

		assertThat(reader.search(KnowledgeSearchQuery.of("100%", null, null)))
			.extracting(DocumentSummary::id)
			.containsExactly(literal);
	}

	@Test
	@DisplayName("태그로 걸러내고 검색어 없이 태그만으로 최신순 조회한다")
	void filtersByTag() {
		UUID older = document("a", "b", "c", 1);
		UUID newer = document("d", "e", "f", 2);
		UUID untagged = document("g", "h", "i", 3);
		tag(older, "java");
		tag(newer, "java");

		assertThat(reader.search(KnowledgeSearchQuery.of(null, "Java", null)))
			.extracting(DocumentSummary::id)
			.containsExactly(newer, older)
			.doesNotContain(untagged);
	}

	@Test
	@DisplayName("검색 결과에 태그가 이름순으로 포함된다")
	void includesTagsInResult() {
		UUID id = document("redis", "b", "c", 1);
		tag(id, "db");
		tag(id, "cache");

		assertThat(reader.search(KnowledgeSearchQuery.of("redis", null, null)).getFirst().tags())
			.containsExactly("cache", "db");
	}

	@Test
	@DisplayName("limit만큼만 돌려준다")
	void appliesLimit() {
		for (int i = 1; i <= 3; i++) {
			document("redis", "b", "c", i);
		}

		assertThat(reader.search(KnowledgeSearchQuery.of("redis", null, 2))).hasSize(2);
	}

	@Test
	@DisplayName("문서를 본문·태그·메타데이터·버전과 함께 읽는다")
	void getsDocumentWithDetail() {
		UUID id = document("제목", "요약", "본문 내용", 1);
		jdbc.sql("UPDATE knowledge.document SET metadata = '{\"source\":\"web\"}'::jsonb WHERE id = ?")
			.param(id).update();
		tag(id, "java");

		DocumentDetail detail = reader.get(id).orElseThrow();

		assertThat(detail.title()).isEqualTo("제목");
		assertThat(detail.summary()).isEqualTo("요약");
		assertThat(detail.body()).isEqualTo("본문 내용");
		assertThat(detail.bodyLength()).isEqualTo(5);
		assertThat(detail.tags()).containsExactly("java");
		assertThat(detail.metadata()).containsEntry("source", "web");
		assertThat(detail.version()).isEqualTo(1);
		assertThat(detail.links()).isEmpty();
	}

	@Test
	@DisplayName("없는 문서는 비어 있다")
	void returnsEmptyForUnknownDocument() {
		assertThat(reader.get(UUID.randomUUID())).isEmpty();
	}

	@Test
	@DisplayName("방향 있는 링크는 나가는 쪽과 들어오는 쪽을 구분한다")
	void distinguishesLinkDirection() {
		UUID part = document("부분", "b", "c", 1);
		UUID whole = document("전체", "b", "c", 2);
		link(part, whole, "PART_OF");

		assertThat(reader.get(part).orElseThrow().links())
			.containsExactly(new DocumentLinkView(whole, "전체", LinkRelation.PART_OF, LinkDirection.OUTGOING));
		assertThat(reader.get(whole).orElseThrow().links())
			.containsExactly(new DocumentLinkView(part, "부분", LinkRelation.PART_OF, LinkDirection.INCOMING));
	}

	@Test
	@DisplayName("RELATED 링크는 어느 쪽에서 읽어도 MUTUAL로 보인다")
	void relatedLinkIsMutualFromBothSides() {
		UUID a = document("A", "b", "c", 1);
		UUID b = document("B", "b", "c", 2);
		boolean aIsLower = jdbc.sql("SELECT ?::uuid < ?::uuid").params(a, b).query(Boolean.class).single();
		UUID low = aIsLower ? a : b;
		UUID high = low.equals(a) ? b : a;
		link(low, high, "RELATED");

		assertThat(reader.get(a).orElseThrow().links())
			.extracting(DocumentLinkView::documentId, DocumentLinkView::direction)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(b, LinkDirection.MUTUAL));
		assertThat(reader.get(b).orElseThrow().links())
			.extracting(DocumentLinkView::documentId, DocumentLinkView::direction)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(a, LinkDirection.MUTUAL));
	}

	@Test
	@DisplayName("태그와 문서 수를 이름순으로 돌려준다")
	void listsTagsWithCounts() {
		UUID first = document("a", "b", "c", 1);
		UUID second = document("d", "e", "f", 2);
		tag(first, "java");
		tag(second, "java");
		tag(second, "db");

		assertThat(reader.listTags())
			.containsExactly(new TagCount(tagId("db"), "db", 1), new TagCount(tagId("java"), "java", 2));
	}

	private UUID document(String title, String summary, String body, int day) {
		OffsetDateTime at = BASE.plusDays(day);
		return jdbc.sql("""
				INSERT INTO knowledge.document (title, summary, body, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?) RETURNING id
				""")
			.params(title, summary, body, at, at)
			.query(UUID.class).single();
	}

	private int tagId(String name) {
		return jdbc.sql("SELECT id FROM knowledge.tag WHERE name = ?").param(name).query(Integer.class).single();
	}

	private void tag(UUID documentId, String name) {
		jdbc.sql("INSERT INTO knowledge.tag (name) VALUES (?) ON CONFLICT (name) DO NOTHING")
			.param(name).update();
		jdbc.sql("""
				INSERT INTO knowledge.document_tag (document_id, tag_id)
				SELECT ?, id FROM knowledge.tag WHERE name = ?
				""")
			.params(documentId, name).update();
	}

	private void link(UUID from, UUID to, String relation) {
		jdbc.sql("INSERT INTO knowledge.document_link (from_id, to_id, relation) VALUES (?, ?, ?)")
			.params(from, to, relation).update();
	}
}
