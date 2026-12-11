package dev.junyoung.omnia.curation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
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
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.ingestion.processing.InboxNotProcessingException;
import dev.junyoung.omnia.ingestion.submission.InboxSubmission;
import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;
import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.write.CreateDocumentCommand;
import dev.junyoung.omnia.knowledge.write.KnowledgeWriter;
import dev.junyoung.omnia.knowledge.write.WriteOperation;

@ApplicationModuleTest(mode = BootstrapMode.ALL_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("Inbox 큐레이션")
class InboxCurationTests {

	@Autowired
	InboxCuration curation;

	@Autowired
	InboxSubmission submission;

	@Autowired
	KnowledgeWriter writer;

	@Autowired
	JdbcClient jdbc;

	private final UUID agent = UUID.randomUUID();

	@Test
	@DisplayName("claim하면 대기 항목을 PROCESSING으로 가져온다")
	void claimsPendingItem() {
		UUID id = submit();

		ClaimedInbox claimed = curation.claim().orElseThrow();

		assertThat(claimed.id()).isEqualTo(id);
		assertThat(status(id)).isEqualTo("PROCESSING");
	}

	@Test
	@DisplayName("문서를 만들고 기존 문서에 연결하면 항목이 COMPLETED가 되고 결과가 기록된다")
	void createsAndLinksDocument() {
		UUID existing = existingDocument("기존");
		UUID inbox = claimedItem();

		CurationResult result = curation.complete(inbox, agent, List.of(
			create("p1", "새 문서"),
			new LinkChange(DocumentTarget.ofRef("p1"), DocumentTarget.ofId(existing), LinkRelation.PART_OF)));

		AppliedDocument created = (AppliedDocument) result.applied().get(0);
		AppliedLink link = (AppliedLink) result.applied().get(1);
		assertThat(created.ref()).isEqualTo("p1");
		assertThat(created.operation()).isEqualTo(WriteOperation.CREATE);
		assertThat(link.fromId()).isEqualTo(created.id());
		assertThat(link.toId()).isEqualTo(existing);
		assertThat(link.operation()).isEqualTo(WriteOperation.CREATE);
		assertThat(status(inbox)).isEqualTo("COMPLETED");
		assertThat(linkExists(created.id(), existing, "PART_OF")).isTrue();
		assertThat(recordedResults(inbox)).containsExactlyInAnyOrder(
			"document:CREATE:" + created.id(), "document_link:CREATE:" + created.id());
	}

	@Test
	@DisplayName("문서를 분할하면 원본을 줄이고 새 문서 둘을 만들어 원본에 잇는다")
	void splitsDocument() {
		UUID original = existingDocument("원본");
		UUID inbox = claimedItem();

		CurationResult result = curation.complete(inbox, agent, List.of(
			new UpdateChange(original, null, "줄인 요약", "줄인 본문", null, null, null),
			create("p1", "분할 1"),
			create("p2", "분할 2"),
			new LinkChange(DocumentTarget.ofRef("p1"), DocumentTarget.ofId(original), LinkRelation.PART_OF),
			new LinkChange(DocumentTarget.ofRef("p2"), DocumentTarget.ofId(original), LinkRelation.PART_OF)));

		assertThat(result.applied()).hasSize(5);
		assertThat(((AppliedDocument) result.applied().get(0)).operation()).isEqualTo(WriteOperation.UPDATE);
		assertThat(bodyOf(original)).isEqualTo("줄인 본문");
		assertThat(childCount(original)).isEqualTo(2);
		assertThat(status(inbox)).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("이미 있는 연결이거나 바뀐 값이 없으면 UNCHANGED로 기록한다")
	void recordsUnchanged() {
		UUID a = existingDocument("a");
		UUID b = existingDocument("b");
		UUID first = claimedItem();
		curation.complete(first, agent, List.of(
			new LinkChange(DocumentTarget.ofId(a), DocumentTarget.ofId(b), LinkRelation.PREREQUISITE)));
		UUID second = claimedItem();

		CurationResult result = curation.complete(second, agent, List.of(
			new LinkChange(DocumentTarget.ofId(a), DocumentTarget.ofId(b), LinkRelation.PREREQUISITE),
			new UpdateChange(a, "a", null, null, null, null, null)));

		assertThat(((AppliedLink) result.applied().get(0)).operation()).isEqualTo(WriteOperation.UNCHANGED);
		assertThat(((AppliedDocument) result.applied().get(1)).operation()).isEqualTo(WriteOperation.UNCHANGED);
		assertThat(recordedResults(second)).allMatch(r -> r.contains(":UNCHANGED:"));
	}

	@Test
	@DisplayName("변경이 없어도 complete할 수 있다")
	void completesWithoutChanges() {
		UUID inbox = claimedItem();

		CurationResult result = curation.complete(inbox, agent, List.of());

		assertThat(result.applied()).isEmpty();
		assertThat(status(inbox)).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("ref가 중복되면 거부한다")
	void rejectsDuplicateRef() {
		UUID inbox = claimedItem();

		assertThatIllegalArgumentException().isThrownBy(() ->
				curation.complete(inbox, agent, List.of(create("p1", "하나"), create("p1", "둘"))))
			.withMessageContaining("duplicate ref");
	}

	@Test
	@DisplayName("만들기 전의 ref를 가리키면 거부한다")
	void rejectsUnknownRef() {
		UUID existing = existingDocument("기존");
		UUID inbox = claimedItem();

		assertThatIllegalArgumentException().isThrownBy(() -> curation.complete(inbox, agent, List.of(
				new LinkChange(DocumentTarget.ofRef("p1"), DocumentTarget.ofId(existing), LinkRelation.RELATED),
				create("p1", "나중에 만듦"))))
			.withMessageContaining("unknown ref");
	}

	@Test
	@DisplayName("없는 문서를 수정하면 DocumentNotFoundException이다")
	void rejectsUnknownDocument() {
		UUID inbox = claimedItem();

		assertThatThrownBy(() -> curation.complete(inbox, agent, List.of(
			new UpdateChange(UUID.randomUUID(), "제목", null, null, null, null, null))))
			.isInstanceOf(DocumentNotFoundException.class);
	}

	@Test
	@DisplayName("PROCESSING이 아닌 항목은 complete할 수 없다")
	void rejectsNonProcessingItem() {
		UUID inbox = submit();

		assertThatThrownBy(() -> curation.complete(inbox, agent, List.of()))
			.isInstanceOf(InboxNotProcessingException.class);
	}

	@Test
	@DisplayName("reject하면 REJECTED가 된다")
	void rejectsItem() {
		UUID inbox = claimedItem();

		curation.reject(inbox, agent, "중복된 내용");

		assertThat(status(inbox)).isEqualTo("REJECTED");
	}

	@Test
	@DisplayName("fail하면 시도가 남아 있어 PENDING으로 돌아간다")
	void failsItem() {
		UUID inbox = claimedItem();

		InboxStatus result = curation.fail(inbox, agent, "LLM 오류");

		assertThat(result).isEqualTo(InboxStatus.PENDING);
		assertThat(status(inbox)).isEqualTo("PENDING");
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("중간에 실패하면 앞서 만든 문서도 반영되지 않고 항목은 PROCESSING으로 남는다")
	void rollsBackEverythingOnFailure() {
		String marker = "롤백-" + UUID.randomUUID();
		UUID inbox = submit();
		curation.claim();
		int tag = jdbc.sql("INSERT INTO knowledge.tag (name) VALUES (:n) RETURNING id")
			.param("n", marker).query(Integer.class).single();

		try {
			assertThatThrownBy(() -> curation.complete(inbox, agent, List.of(
				new CreateChange("p1", marker, "요약", "본문", List.of(tag), null, null),
				new LinkChange(DocumentTarget.ofRef("p1"), DocumentTarget.ofRef("없음"), LinkRelation.RELATED))))
				.isInstanceOf(IllegalArgumentException.class);

			assertThat(jdbc.sql("select count(*) from knowledge.document where title = :t")
				.param("t", marker).query(Long.class).single()).isZero();
			assertThat(status(inbox)).isEqualTo("PROCESSING");
		} finally {
			jdbc.sql("delete from ingestion.inbox where id = :id").param("id", inbox).update();
			jdbc.sql("delete from knowledge.tag where id = :id").param("id", tag).update();
		}
	}

	private CreateChange create(String ref, String title) {
		return new CreateChange(ref, title, "요약", "본문", List.of(defaultTag()), null, null);
	}

	private int defaultTag() {
		return jdbc.sql("""
				INSERT INTO knowledge.tag (name) VALUES ('default')
				ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id
				""").query(Integer.class).single();
	}

	private UUID existingDocument(String title) {
		return writer.create(new CreateDocumentCommand(title, "요약", "본문", List.of(defaultTag()), null, null)).id();
	}

	private UUID submit() {
		return submission.submit(new InboxSubmitCommand("제목", "본문", Map.of(), UUID.randomUUID()));
	}

	private UUID claimedItem() {
		UUID id = submit();
		curation.claim();
		return id;
	}

	private String status(UUID inboxId) {
		return jdbc.sql("select status from ingestion.inbox where id = :id")
			.param("id", inboxId).query(String.class).single();
	}

	private String bodyOf(UUID documentId) {
		return jdbc.sql("select body from knowledge.document where id = :id")
			.param("id", documentId).query(String.class).single();
	}

	private boolean linkExists(UUID from, UUID to, String relation) {
		return jdbc.sql("select count(*) from knowledge.document_link "
				+ "where from_id = :f and to_id = :t and relation = :r")
			.param("f", from).param("t", to).param("r", relation).query(Long.class).single() == 1;
	}

	private long childCount(UUID parent) {
		return jdbc.sql("select count(*) from knowledge.document_link where to_id = :p and relation = 'PART_OF'")
			.param("p", parent).query(Long.class).single();
	}

	private List<String> recordedResults(UUID inboxId) {
		return jdbc.sql("""
				select r.target_type || ':' || r.operation || ':' || r.target_id
				from ingestion.results r join ingestion.history h on h.id = r.history_id
				where h.inbox_id = :id
				""").param("id", inboxId).query(String.class).list();
	}
}
