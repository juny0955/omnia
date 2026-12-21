package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;

// 동시 보고를 확인하려면 커밋된 데이터가 필요해 트랜잭션 롤백을 쓰지 않고 직접 지운다.
@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@DisplayName("에이전트 피드백 저장")
class FeedbackServiceTests {

	@Autowired MemoryFeedback feedback;
	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired JdbcClient jdbc;

	private final List<UUID> memories = new ArrayList<>();
	private final UUID agent = UUID.randomUUID();
	private final MemoryAudience audience = new MemoryAudience(agent, null, null);

	@AfterEach
	void cleanUp() {
		for (UUID id : memories) {
			jdbc.sql("DELETE FROM memory.feedback WHERE memory_id = :id").param("id", id).update();
			jdbc.sql("DELETE FROM memory.revision WHERE memory_id = :id").param("id", id).update();
			jdbc.sql("DELETE FROM memory.evidence WHERE proposal_id IN (SELECT id FROM memory.proposal WHERE memory_id = :id)")
				.param("id", id).update();
			jdbc.sql("DELETE FROM memory.proposal WHERE memory_id = :id").param("id", id).update();
			jdbc.sql("DELETE FROM memory.memory WHERE id = :id").param("id", id).update();
		}
	}

	private MemoryView active() {
		String title = "규칙-" + UUID.randomUUID();
		ProposalView p = proposals.propose(new MemoryDraft(title, "본문", "GLOBAL", null), List.of(), true);
		proposals.decide(p.id(), p.version(), "APPROVE");
		MemoryView m = memory.list().stream().filter(v -> v.title().equals(title)).findFirst().orElseThrow();
		memories.add(m.id());
		return m;
	}

	private long count(UUID memoryId) {
		return jdbc.sql("SELECT count(*) FROM memory.feedback WHERE memory_id = :id").param("id", memoryId)
			.query(Long.class).single();
	}

	@Test
	@DisplayName("정상 보고는 AGENT:{id} 출처로 저장된다")
	void savesWithAgentSource() {
		MemoryView m = active();

		FeedbackReceipt receipt = feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "HELPFUL", null));

		assertThat(receipt.duplicate()).isFalse();
		assertThat(feedback.list(m.id())).singleElement()
			.satisfies(v -> {
				assertThat(v.source()).isEqualTo("AGENT:" + agent);
				assertThat(v.version()).isEqualTo(m.version());
			});
	}

	@Test
	@DisplayName("같은 보고를 반복해도 1건만 남고 먼저 기록된 id로 응답한다")
	void repeatedReportKeepsOne() {
		MemoryView m = active();
		var command = new FeedbackCommand(m.id(), m.version(), "HELPFUL", null);

		FeedbackReceipt first = feedback.submitByAgent(agent, audience, command);
		FeedbackReceipt again = feedback.submitByAgent(agent, audience, command);

		assertThat(again.duplicate()).isTrue();
		assertThat(again.id()).isEqualTo(first.id());
		assertThat(count(m.id())).isEqualTo(1);
	}

	@Test
	@DisplayName("작업과 정정은 별도 보고로 저장한다")
	void storesTasksAndCorrections() {
		MemoryView m = active();
		UUID task = UUID.randomUUID();
		var first = new FeedbackCommand(m.id(), m.version(), "HELPFUL", "이유", task, null);
		feedback.submitByAgent(agent, audience, first);
		assertThat(feedback.submitByAgent(agent, audience, first).duplicate()).isTrue();
		feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "HELPFUL", "이유", UUID.randomUUID(), null));
		feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "INCORRECT", "이유", task, null));
		feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "HELPFUL", "다른 이유", task, null));
		assertThat(count(m.id())).isEqualTo(4);
		assertThat(feedback.list(m.id())).extracting(v -> v.taskId()).contains(task);
	}

	@Test
	@DisplayName("요청 식별자는 최초 저장된 응답을 돌려준다")
	void explicitRequestIdReturnsStoredReceipt() {
		MemoryView firstMemory = active();
		MemoryView secondMemory = active();
		var first = feedback.submitByAgent(agent, audience, new FeedbackCommand(firstMemory.id(), firstMemory.version(), "HELPFUL", null, null, "request"));
		var repeated = feedback.submitByAgent(agent, audience, new FeedbackCommand(secondMemory.id(), secondMemory.version(), "INCORRECT", null, null, "request"));
		assertThat(repeated.duplicate()).isTrue();
		assertThat(repeated.id()).isEqualTo(first.id());
		assertThat(repeated.memoryId()).isEqualTo(firstMemory.id());
		assertThat(repeated.outcome()).isEqualTo("HELPFUL");
		assertThat(count(secondMemory.id())).isZero();
	}

	@Test
	@DisplayName("다른 version이나 다른 에이전트의 보고는 별도로 저장된다")
	void differentVersionOrAgentIsStoredSeparately() {
		MemoryView v1 = active();
		MemoryView v2 = memory.change(v1.id(), v1.version(), "SUSPEND", null);
		MemoryView v3 = memory.change(v2.id(), v2.version(), "RESUME", null);
		UUID other = UUID.randomUUID();

		feedback.submitByAgent(agent, audience, new FeedbackCommand(v1.id(), v1.version(), "HELPFUL", null));
		feedback.submitByAgent(agent, audience, new FeedbackCommand(v3.id(), v3.version(), "HELPFUL", null));
		feedback.submitByAgent(other, new MemoryAudience(other, null, null), new FeedbackCommand(v1.id(), v1.version(), "HELPFUL", null));

		assertThat(count(v1.id())).isEqualTo(3);
	}

	@Test
	@DisplayName("없는 memory와 revision에 없는 version은 거부한다")
	void rejectsUnknownMemoryAndVersion() {
		MemoryView m = active();

		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, new FeedbackCommand(UUID.randomUUID(), 1, "HELPFUL", null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version() + 1, "HELPFUL", null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), 0, "HELPFUL", null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(count(m.id())).isZero();
	}

	@Test
	@DisplayName("outcome과 reason을 저장하고 비밀값은 가리며 처음 결과를 유지한다")
	void storesOutcomeAndKeepsFirst() {
		MemoryView m = active();

		var first = feedback.submitByAgent(agent, audience,
			new FeedbackCommand(m.id(), m.version(), "OUTDATED", "token=abc123 라서 낡았다", null, "same"));
		var again = feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "HELPFUL", null, null, "same"));

		assertThat(again.duplicate()).isTrue();
		assertThat(again.outcome()).isEqualTo("OUTDATED");
		assertThat(feedback.list(m.id())).singleElement().satisfies(v -> {
			assertThat(v.outcome()).isEqualTo("OUTDATED");
			assertThat(v.reason()).doesNotContain("abc123").contains("[REDACTED]");
		});
	}

	@Test
	@DisplayName("잘못된 outcome과 너무 긴 reason은 거부한다")
	void rejectsBadOutcomeAndLongReason() {
		MemoryView m = active();

		for (String outcome : new String[] {null, "", "GOOD"})
			assertThatThrownBy(() -> feedback.submitByAgent(agent, audience,
				new FeedbackCommand(m.id(), m.version(), outcome, null))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience,
			new FeedbackCommand(m.id(), m.version(), "HELPFUL", "가".repeat(1001)))).isInstanceOf(IllegalArgumentException.class);
		assertThat(count(m.id())).isZero();
	}

	@Test
	@DisplayName("동시에 같은 보고가 와도 1건만 저장된다")
	void concurrentDuplicatesKeepOne() throws Exception {
		MemoryView m = active();
		int threads = 8;
		var start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		try {
			List<CompletableFuture<FeedbackReceipt>> calls = new ArrayList<>();
			for (int i = 0; i < threads; i++)
				calls.add(CompletableFuture.supplyAsync(() -> {
					try {
						start.await();
					} catch (InterruptedException e) {
						throw new IllegalStateException(e);
					}
					return feedback.submitByAgent(agent, audience, new FeedbackCommand(m.id(), m.version(), "HELPFUL", null));
				}, pool));
			start.countDown();
			List<FeedbackReceipt> receipts = calls.stream().map(CompletableFuture::join).toList();

			assertThat(receipts).extracting(FeedbackReceipt::id).containsOnly(receipts.get(0).id());
			assertThat(count(m.id())).isEqualTo(1);
		} finally {
			pool.shutdownNow();
		}
	}
}
