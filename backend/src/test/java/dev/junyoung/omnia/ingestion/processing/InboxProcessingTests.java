package dev.junyoung.omnia.ingestion.processing;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.submission.InboxSubmission;
import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("Inbox 처리")
class InboxProcessingTests {

	@Autowired
	InboxSubmission submission;

	@Autowired
	InboxProcessing processing;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	PlatformTransactionManager transactionManager;

	private final UUID submitter = UUID.randomUUID();
	private final UUID curator = UUID.randomUUID();

	@Test
	@DisplayName("claim하면 PROCESSING으로 바뀌고 내용과 시도 횟수를 반환한다")
	void claimMarksProcessing() {
		UUID id = submit("제목", "본문");

		ClaimedInbox claimed = processing.claim().orElseThrow();

		assertThat(claimed.id()).isEqualTo(id);
		assertThat(claimed.title()).isEqualTo("제목");
		assertThat(claimed.content()).isEqualTo("본문");
		assertThat(claimed.metadata()).containsEntry("source", "web");
		assertThat(claimed.attempt()).isEqualTo(1);
		assertThat(row(id).get("status")).isEqualTo("PROCESSING");
		assertThat(row(id).get("started_set")).isEqualTo(true);
		assertThat(row(id).get("attempt_count")).isEqualTo(1);
	}

	@Test
	@DisplayName("대기 항목이 없으면 비어 있다")
	void claimReturnsEmptyWhenNothingPending() {
		assertThat(processing.claim()).isEmpty();
	}

	@Test
	@DisplayName("가장 오래된 항목부터 가져온다")
	void claimTakesOldestFirst() {
		UUID newer = submit("새것", "본문");
		UUID older = submit("옛것", "본문");
		age(older, 60);

		assertThat(processing.claim().orElseThrow().id()).isEqualTo(older);
		assertThat(processing.claim().orElseThrow().id()).isEqualTo(newer);
		assertThat(processing.claim()).isEmpty();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("다른 트랜잭션이 잠근 항목은 건너뛴다")
	void claimSkipsLockedItem() {
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		TransactionTemplate other = new TransactionTemplate(transactionManager);
		other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		UUID first = tx.execute(status -> {
			UUID id = submit("첫째", "본문");
			age(id, 60);
			return id;
		});
		UUID second = tx.execute(status -> submit("둘째", "본문"));

		try {
			tx.executeWithoutResult(status -> {
				assertThat(processing.claim().orElseThrow().id()).isEqualTo(first);
				UUID claimedByOther = other.execute(inner -> processing.claim().orElseThrow().id());
				assertThat(claimedByOther).isEqualTo(second);
			});
		} finally {
			tx.executeWithoutResult(status -> jdbc.sql("delete from ingestion.inbox where id in (:a, :b)")
				.param("a", first).param("b", second).update());
		}
	}

	@Test
	@DisplayName("제한 시간을 넘긴 PROCESSING 항목은 다시 가져온다")
	void claimReclaimsStaleItem() {
		UUID id = submit("제목", "본문");
		processing.claim();
		startedAgo(id, 11);

		ClaimedInbox claimed = processing.claim().orElseThrow();

		assertThat(claimed.id()).isEqualTo(id);
		assertThat(claimed.attempt()).isEqualTo(2);
	}

	@Test
	@DisplayName("제한 시간 안의 PROCESSING 항목은 가져오지 않는다")
	void claimLeavesFreshProcessingItem() {
		submit("제목", "본문");
		processing.claim();

		assertThat(processing.claim()).isEmpty();
	}

	@Test
	@DisplayName("시도를 모두 소진하고 제한 시간을 넘긴 항목은 FAILED가 된다")
	void claimFailsExhaustedStaleItem() {
		UUID id = submit("제목", "본문");
		jdbc.sql("update ingestion.inbox set attempt_count = 3, status = 'PROCESSING', started_at = now() "
				+ "where id = :id").param("id", id).update();
		startedAgo(id, 11);

		assertThat(processing.claim()).isEmpty();
		assertThat(row(id).get("status")).isEqualTo("FAILED");
		assertThat(row(id).get("started_set")).isEqualTo(false);
	}

	@Test
	@DisplayName("complete하면 COMPLETED가 되고 이력과 결과가 기록된다")
	void completeRecordsHistoryAndResults() {
		UUID id = submit("제목", "본문");
		processing.claim();
		UUID doc = UUID.randomUUID();
		UUID link = UUID.randomUUID();

		processing.complete(id, curator, List.of(
			new ProcessingResult("knowledge", "document", doc, ProcessingOperation.CREATE),
			new ProcessingResult("knowledge", "document_link", link, ProcessingOperation.CREATE)));

		Map<String, Object> row = row(id);
		assertThat(row.get("status")).isEqualTo("COMPLETED");
		assertThat(row.get("started_set")).isEqualTo(false);
		assertThat(row.get("processed_set")).isEqualTo(true);
		Map<String, Object> history = history(id).getFirst();
		assertThat(history.get("status")).isEqualTo("COMPLETED");
		assertThat(history.get("processed_by")).isEqualTo(curator);
		assertThat(history.get("attempt")).isEqualTo(1);
		assertThat(jdbc.sql("select count(*) from ingestion.results r join ingestion.history h on h.id = r.history_id "
				+ "where h.inbox_id = :id").param("id", id).query(Long.class).single()).isEqualTo(2L);
	}

	@Test
	@DisplayName("결과가 비어 있어도 complete할 수 있다")
	void completeAllowsEmptyResults() {
		UUID id = submit("제목", "본문");
		processing.claim();

		processing.complete(id, curator, List.of());

		assertThat(row(id).get("status")).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("reject하면 REJECTED가 되고 사유가 기록된다")
	void rejectRecordsReason() {
		UUID id = submit("제목", "본문");
		processing.claim();

		processing.reject(id, curator, "  중복된 내용  ");

		assertThat(row(id).get("status")).isEqualTo("REJECTED");
		assertThat(row(id).get("processed_set")).isEqualTo(true);
		Map<String, Object> history = history(id).getFirst();
		assertThat(history.get("status")).isEqualTo("REJECTED");
		assertThat(history.get("reason")).isEqualTo("중복된 내용");
	}

	@Test
	@DisplayName("reject 사유가 비어 있으면 거부한다")
	void rejectRequiresReason() {
		UUID id = submit("제목", "본문");
		processing.claim();

		assertThatIllegalArgumentException().isThrownBy(() -> processing.reject(id, curator, " "));
	}

	@Test
	@DisplayName("선점 취소는 시도와 이력을 남기지 않는다")
	void releaseDoesNotConsumeAttempt() {
		UUID id = submit("제목", "본문");
		processing.claim();
		processing.fail(id, curator, "오류");
		processing.claim();

		processing.release(id);

		assertThat(row(id).get("status")).isEqualTo("PENDING");
		assertThat(row(id).get("started_set")).isEqualTo(false);
		assertThat(row(id).get("attempt_count")).isEqualTo(1);
		assertThat(history(id)).hasSize(1);
		assertThat(processing.claim().orElseThrow().attempt()).isEqualTo(2);
	}

	@Test
	@DisplayName("시도가 남아 있으면 fail은 PENDING으로 되돌리고 다음 claim이 시도 2회로 가져온다")
	void failReturnsToPending() {
		UUID id = submit("제목", "본문");
		processing.claim();

		InboxStatus status = processing.fail(id, curator, "LLM 오류");

		assertThat(status).isEqualTo(InboxStatus.PENDING);
		assertThat(row(id).get("status")).isEqualTo("PENDING");
		assertThat(row(id).get("started_set")).isEqualTo(false);
		Map<String, Object> history = history(id).getFirst();
		assertThat(history.get("status")).isEqualTo("FAILED");
		assertThat(history.get("error_message")).isEqualTo("LLM 오류");
		assertThat(processing.claim().orElseThrow().attempt()).isEqualTo(2);
	}

	@Test
	@DisplayName("세 번째 실패는 FAILED로 확정하고 더는 가져오지 않는다")
	void failExhaustsAttempts() {
		UUID id = submit("제목", "본문");
		processing.claim();
		processing.fail(id, curator, "오류 1");
		processing.claim();
		processing.fail(id, curator, "오류 2");
		processing.claim();

		InboxStatus status = processing.fail(id, curator, "오류 3");

		assertThat(status).isEqualTo(InboxStatus.FAILED);
		assertThat(row(id).get("status")).isEqualTo("FAILED");
		assertThat(history(id)).hasSize(3);
		assertThat(processing.claim()).isEmpty();
	}

	@Test
	@DisplayName("fail 오류 메시지가 비어 있으면 거부한다")
	void failRequiresErrorMessage() {
		UUID id = submit("제목", "본문");
		processing.claim();

		assertThatIllegalArgumentException().isThrownBy(() -> processing.fail(id, curator, ""));
	}

	@Test
	@DisplayName("PROCESSING이 아닌 항목은 처리할 수 없다")
	void rejectsNonProcessingItem() {
		UUID id = submit("제목", "본문");

		assertThatThrownBy(() -> processing.release(id))
			.isInstanceOf(InboxNotProcessingException.class);
		assertThatThrownBy(() -> processing.complete(id, curator, List.of()))
			.isInstanceOf(InboxNotProcessingException.class);
		assertThatThrownBy(() -> processing.reject(id, curator, "사유"))
			.isInstanceOf(InboxNotProcessingException.class);
		assertThatThrownBy(() -> processing.fail(id, curator, "오류"))
			.isInstanceOf(InboxNotProcessingException.class);
	}

	@Test
	@DisplayName("이미 완료한 항목을 다시 complete하면 거부한다")
	void rejectsCompletingTwice() {
		UUID id = submit("제목", "본문");
		processing.claim();
		processing.complete(id, curator, List.of());

		assertThatThrownBy(() -> processing.complete(id, curator, List.of()))
			.isInstanceOf(InboxNotProcessingException.class);
	}

	@Test
	@DisplayName("없는 항목은 처리할 수 없다")
	void rejectsUnknownItem() {
		assertThatThrownBy(() -> processing.complete(UUID.randomUUID(), curator, List.of()))
			.isInstanceOf(InboxNotFoundException.class);
	}

	private UUID submit(String title, String content) {
		return submission.submit(new InboxSubmitCommand(title, content, Map.of("source", "web"), submitter));
	}

	private void age(UUID id, int minutes) {
		jdbc.sql("update ingestion.inbox set created_at = now() - make_interval(mins => :m) where id = :id")
			.param("m", minutes).param("id", id).update();
	}

	private void startedAgo(UUID id, int minutes) {
		jdbc.sql("update ingestion.inbox set started_at = now() - make_interval(mins => :m), "
				+ "created_at = now() - make_interval(mins => :m + 1) where id = :id")
			.param("m", minutes).param("id", id).update();
	}

	private Map<String, Object> row(UUID id) {
		return jdbc.sql("""
				select status, attempt_count,
				       started_at is not null as started_set,
				       processed_at is not null as processed_set
				from ingestion.inbox where id = :id
				""")
			.param("id", id)
			.query()
			.singleRow();
	}

	private List<Map<String, Object>> history(UUID id) {
		return jdbc.sql("select * from ingestion.history where inbox_id = :id order by attempt")
			.param("id", id)
			.query()
			.listOfRows();
	}
}
