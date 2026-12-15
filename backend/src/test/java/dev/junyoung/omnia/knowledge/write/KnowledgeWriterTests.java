package dev.junyoung.omnia.knowledge.write;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.knowledge.LinkDirection;
import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.TagNotFoundException;
import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.TagCount;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("지식 쓰기")
class KnowledgeWriterTests {

	@Autowired
	KnowledgeWriter writer;

	@Autowired
	KnowledgeReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("문서를 만들면 모든 필드와 태그가 저장되고 버전은 1이다")
	void createsDocument() {
		DocumentWriteResult result = writer.create(new CreateDocumentCommand(
			"제목", "요약", "본문", List.of(tag("java"), tag("db")), null, Map.of("source", "web")));

		assertThat(result.operation()).isEqualTo(WriteOperation.CREATE);
		DocumentDetail detail = reader.get(result.id()).orElseThrow();
		assertThat(detail.title()).isEqualTo("제목");
		assertThat(detail.summary()).isEqualTo("요약");
		assertThat(detail.body()).isEqualTo("본문");
		assertThat(detail.tags()).containsExactly("db", "java");
		assertThat(detail.metadata()).containsEntry("source", "web");
		assertThat(detail.version()).isEqualTo(1);
	}

	@Test
	@DisplayName("여러 문서가 같은 태그를 공유한다")
	void sharesTagAcrossDocuments() {
		int java = tag("java");
		UUID first = writer.create(create("a", java)).id();
		UUID second = writer.create(create("b", java)).id();

		assertThat(reader.get(first).orElseThrow().tags()).containsExactly("java");
		assertThat(reader.get(second).orElseThrow().tags()).containsExactly("java");
	}

	@Test
	@DisplayName("없는 태그 id로 만들면 TagNotFoundException이다")
	void createWithUnknownTag() {
		assertThatThrownBy(() -> writer.create(create("제목", 9_999_999)))
			.isInstanceOf(TagNotFoundException.class);
	}

	@Test
	@DisplayName("일부 필드만 수정하면 나머지는 유지되고 버전이 오른다")
	void updatesOnlyGivenFields() {
		UUID id = writer.create(create("제목", tag("java"))).id();

		DocumentWriteResult result = writer.update(
			new UpdateDocumentCommand(id, "새 제목", null, null, null, null, null));

		assertThat(result.operation()).isEqualTo(WriteOperation.UPDATE);
		DocumentDetail detail = reader.get(id).orElseThrow();
		assertThat(detail.title()).isEqualTo("새 제목");
		assertThat(detail.summary()).isEqualTo("요약");
		assertThat(detail.body()).isEqualTo("본문");
		assertThat(detail.tags()).containsExactly("java");
		assertThat(detail.version()).isEqualTo(2);
	}

	@Test
	@DisplayName("본문과 요약을 함께 바꾼다")
	void updatesBodyWithSummary() {
		UUID id = writer.create(create("제목")).id();

		writer.update(new UpdateDocumentCommand(id, null, "새 요약", "새 본문", null, null, null));

		DocumentDetail detail = reader.get(id).orElseThrow();
		assertThat(detail.summary()).isEqualTo("새 요약");
		assertThat(detail.body()).isEqualTo("새 본문");
	}

	@Test
	@DisplayName("같은 값으로 수정하면 UNCHANGED이고 버전이 오르지 않는다")
	void unchangedWhenValuesAreSame() {
		int java = tag("java");
		int db = tag("db");
		UUID id = writer.create(new CreateDocumentCommand(
			"제목", "요약", "본문", List.of(java, db), null, Map.of("k", "v"))).id();

		DocumentWriteResult result = writer.update(new UpdateDocumentCommand(
			id, "제목", "요약", "본문", List.of(db, java), null, Map.of("k", "v")));

		assertThat(result.operation()).isEqualTo(WriteOperation.UNCHANGED);
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(1);
	}

	@Test
	@DisplayName("태그는 통째로 교체한다")
	void replacesTags() {
		UUID id = writer.create(create("제목", tag("java"), tag("db"))).id();

		writer.update(new UpdateDocumentCommand(id, null, null, null, List.of(tag("redis")), null, null));

		assertThat(reader.get(id).orElseThrow().tags()).containsExactly("redis");
	}

	@Test
	@DisplayName("태그만 바뀌어도 UPDATE이고 버전이 오른다")
	void tagOnlyChangeIsUpdate() {
		UUID id = writer.create(create("제목", tag("java"))).id();

		DocumentWriteResult result = writer.update(
			new UpdateDocumentCommand(id, null, null, null, List.of(tag("db")), null, null));

		assertThat(result.operation()).isEqualTo(WriteOperation.UPDATE);
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(2);
	}

	@Test
	@DisplayName("없는 태그 id로 수정하면 TagNotFoundException이고 기존 태그는 유지된다")
	void updateWithUnknownTag() {
		UUID id = writer.create(create("제목", tag("java"))).id();

		assertThatThrownBy(() -> writer.update(
			new UpdateDocumentCommand(id, null, null, null, List.of(9_999_999), null, null)))
			.isInstanceOf(TagNotFoundException.class);
		assertThat(reader.get(id).orElseThrow().tags()).containsExactly("java");
	}

	@Test
	@DisplayName("새 태그 이름은 태그를 만들어 문서에 연결하고 기존 태그 id와 함께 쓴다")
	void createsAndLinksNewTags() {
		int java = tag("java");

		UUID id = writer.create(new CreateDocumentCommand(
			"제목", "요약", "본문", List.of(java), List.of("Redis", "cache"), null)).id();

		assertThat(reader.get(id).orElseThrow().tags()).containsExactly("cache", "java", "redis");
		assertThat(reader.listTags()).extracting(TagCount::name).contains("redis", "cache");
	}

	@Test
	@DisplayName("새 태그 이름이 이미 있는 태그면 새로 만들지 않고 그 태그를 연결한다")
	void newTagNameReusesExistingTag() {
		tag("java");

		UUID id = writer.create(new CreateDocumentCommand(
			"제목", "요약", "본문", null, List.of("JAVA"), null)).id();

		assertThat(reader.get(id).orElseThrow().tags()).containsExactly("java");
		assertThat(jdbc.sql("SELECT count(*) FROM knowledge.tag WHERE name = 'java'").query(Long.class).single())
			.isEqualTo(1L);
	}

	@Test
	@DisplayName("수정에서 새 태그 이름만 주면 그 태그로 통째로 교체한다")
	void updateWithNewTagNamesReplaces() {
		UUID id = writer.create(create("제목", tag("java"))).id();

		DocumentWriteResult result = writer.update(
			new UpdateDocumentCommand(id, null, null, null, null, List.of("redis"), null));

		assertThat(result.operation()).isEqualTo(WriteOperation.UPDATE);
		assertThat(reader.get(id).orElseThrow().tags()).containsExactly("redis");
	}

	@Test
	@DisplayName("태그 id와 새 태그 이름이 현재 태그와 같으면 UNCHANGED이다")
	void sameTagsViaNewTagNamesIsUnchanged() {
		int java = tag("java");
		UUID id = writer.create(create("제목", java)).id();

		DocumentWriteResult result = writer.update(
			new UpdateDocumentCommand(id, null, null, null, null, List.of("java"), null));

		assertThat(result.operation()).isEqualTo(WriteOperation.UNCHANGED);
	}

	@Test
	@DisplayName("메타데이터는 통째로 교체한다")
	void replacesMetadata() {
		UUID id = writer.create(new CreateDocumentCommand("제목", "요약", "본문", List.of(tag("java")), null, Map.of("a", "1"))).id();

		writer.update(new UpdateDocumentCommand(id, null, null, null, null, null, Map.of("b", "2")));

		assertThat(reader.get(id).orElseThrow().metadata()).containsOnlyKeys("b");
	}

	@Test
	@DisplayName("없는 문서를 수정하면 DocumentNotFoundException이다")
	void updateUnknownDocument() {
		assertThatThrownBy(() -> writer.update(
			new UpdateDocumentCommand(UUID.randomUUID(), "제목", null, null, null, null, null)))
			.isInstanceOf(DocumentNotFoundException.class);
	}

	@Test
	@DisplayName("방향 있는 링크를 만들면 CREATE이고 다시 만들면 UNCHANGED이다")
	void linksIdempotently() {
		UUID part = writer.create(create("부분")).id();
		UUID whole = writer.create(create("전체")).id();
		LinkCommand command = new LinkCommand(part, whole, LinkRelation.PART_OF);

		assertThat(writer.link(command).operation()).isEqualTo(WriteOperation.CREATE);
		assertThat(writer.link(command).operation()).isEqualTo(WriteOperation.UNCHANGED);
		assertThat(reader.get(part).orElseThrow().links()).singleElement()
			.satisfies(link -> {
				assertThat(link.documentId()).isEqualTo(whole);
				assertThat(link.direction()).isEqualTo(LinkDirection.OUTGOING);
			});
	}

	@Test
	@DisplayName("RELATED는 어느 순서로 요청해도 한 건만 저장되고 양쪽에서 MUTUAL로 보인다")
	void relatedLinkIsOrderIndependent() {
		UUID a = writer.create(create("A")).id();
		UUID b = writer.create(create("B")).id();

		assertThat(writer.link(new LinkCommand(a, b, LinkRelation.RELATED)).operation())
			.isEqualTo(WriteOperation.CREATE);
		assertThat(writer.link(new LinkCommand(b, a, LinkRelation.RELATED)).operation())
			.isEqualTo(WriteOperation.UNCHANGED);

		assertThat(jdbc.sql("SELECT count(*) FROM knowledge.document_link").query(Long.class).single())
			.isEqualTo(1L);
		assertThat(reader.get(a).orElseThrow().links()).singleElement()
			.satisfies(link -> assertThat(link.direction()).isEqualTo(LinkDirection.MUTUAL));
		assertThat(reader.get(b).orElseThrow().links()).singleElement()
			.satisfies(link -> assertThat(link.direction()).isEqualTo(LinkDirection.MUTUAL));
	}

	@Test
	@DisplayName("없는 문서와는 링크할 수 없다")
	void linkUnknownDocument() {
		UUID id = writer.create(create("A")).id();

		assertThatThrownBy(() -> writer.link(new LinkCommand(id, UUID.randomUUID(), LinkRelation.RELATED)))
			.isInstanceOf(DocumentNotFoundException.class);
	}

	@Test
	@DisplayName("링크를 끊으면 DELETE이고 없으면 UNCHANGED이다")
	void unlinks() {
		UUID a = writer.create(create("A")).id();
		UUID b = writer.create(create("B")).id();
		writer.link(new LinkCommand(a, b, LinkRelation.RELATED));

		assertThat(writer.unlink(new LinkCommand(b, a, LinkRelation.RELATED)).operation())
			.isEqualTo(WriteOperation.DELETE);
		assertThat(writer.unlink(new LinkCommand(a, b, LinkRelation.RELATED)).operation())
			.isEqualTo(WriteOperation.UNCHANGED);
		assertThat(reader.get(a).orElseThrow().links()).isEmpty();
	}

	private int tag(String name) {
		return jdbc.sql("""
				INSERT INTO knowledge.tag (name) VALUES (?)
				ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id
				""")
			.param(name).query(Integer.class).single();
	}

	private CreateDocumentCommand create(String title, Integer... tagIds) {
		List<Integer> ids = tagIds.length == 0 ? List.of(tag("default")) : List.of(tagIds);
		return new CreateDocumentCommand(title, "요약", "본문", ids, null, null);
	}
}
