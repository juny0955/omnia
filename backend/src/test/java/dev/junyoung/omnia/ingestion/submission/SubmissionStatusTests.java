package dev.junyoung.omnia.ingestion.submission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.ingestion.InboxStatus;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("제출 상태 조회")
class SubmissionStatusTests {

	@Autowired
	InboxSubmission inboxSubmission;

	@Autowired
	JdbcClient jdbc;

	private final UUID agent = UUID.randomUUID();

	@Test
	@DisplayName("방금 제출한 항목은 PENDING이고 처리 시각이 없다")
	void freshSubmissionIsPending() {
		UUID id = submit(agent);

		SubmissionStatus status = inboxSubmission.findStatus(id, agent).orElseThrow();

		assertThat(status.id()).isEqualTo(id);
		assertThat(status.status()).isEqualTo(InboxStatus.PENDING);
		assertThat(status.createdAt()).isNotNull();
		assertThat(status.processedAt()).isNull();
	}

	@Test
	@DisplayName("처리 중인 항목은 PROCESSING이다")
	void reportsProcessing() {
		UUID id = submit(agent);
		jdbc.sql("update ingestion.inbox set status = 'PROCESSING', started_at = now(), attempt_count = 1 where id = :id")
			.param("id", id).update();

		assertThat(inboxSubmission.findStatus(id, agent).orElseThrow().status()).isEqualTo(InboxStatus.PROCESSING);
	}

	@Test
	@DisplayName("확정된 항목은 COMPLETED이고 처리 시각이 있다")
	void reportsCompletedWithProcessedAt() {
		UUID id = submit(agent);
		jdbc.sql("update ingestion.inbox set status = 'COMPLETED', processed_at = now() where id = :id")
			.param("id", id).update();

		SubmissionStatus status = inboxSubmission.findStatus(id, agent).orElseThrow();

		assertThat(status.status()).isEqualTo(InboxStatus.COMPLETED);
		assertThat(status.processedAt()).isNotNull();
	}

	@Test
	@DisplayName("다른 제출자의 항목은 없는 것처럼 비어 있다")
	void hidesOtherSubmittersItem() {
		UUID id = submit(agent);

		assertThat(inboxSubmission.findStatus(id, UUID.randomUUID())).isEmpty();
	}

	@Test
	@DisplayName("없는 항목은 비어 있다")
	void emptyForUnknownId() {
		assertThat(inboxSubmission.findStatus(UUID.randomUUID(), agent)).isEmpty();
	}

	private UUID submit(UUID submitter) {
		return inboxSubmission.submit(new InboxSubmitCommand("제목", "본문", null, submitter));
	}
}
