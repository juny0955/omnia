package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningModel;

@DisplayName("메모리 회귀: 동시성·재시도·장애 격리")
class MemoryRegressionRecoveryTests extends MemoryRegressionSupport {
	private static final LearningModel NEW_RULE = input -> new LearningDecision(List.of(new LearningDecision.Finding(
		"NEW", List.of(0), "규칙", "항상 확인한다", null, true, "근거")));

	@Test
	@DisplayName("같은 제안을 동시에 승인하면 하나만 성공하고 같은 규칙의 두 번째 대기 제안은 거부된다")
	void concurrentApprovalAndDuplicatePending() throws Exception {
		var created = proposals.propose(new MemoryDraft("규칙", "본문", "GLOBAL", null), List.of(), false);
		var body = Map.of("version", created.version(), "action", "APPROVE");
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Integer> approve = () -> {
				start.await();
				return adminPost("/api/admin/memory/proposals/" + created.id(), body).andReturn().getResponse().getStatus();
			};
			var results = List.of(pool.submit(approve), pool.submit(approve));
			start.countDown();
			List<Integer> statuses = List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
			assertThat(statuses).containsExactlyInAnyOrder(204, 409);
		} finally {
			pool.shutdownNow();
		}
		assertThat(jdbc.sql("SELECT count(*) FROM memory.revision").query(Long.class).single()).isEqualTo(1);

		var rule = memory.list().getFirst();
		Map<String, Object> suspend = Map.of("action", "SUSPEND", "reason", "중지", "sources", List.of(Map.of("memoryId", rule.id(), "version", rule.version())),
			"outputs", List.of(), "experienceIds", List.of());
		adminPost("/api/admin/memory/proposals", suspend).andExpect(status().isOk());
		adminPost("/api/admin/memory/proposals", suspend).andExpect(status().is4xxClientError());
		assertThat(pending()).hasSize(1);
	}

	@Test
	@DisplayName("학습 모델 실패는 경험을 FAILED로 남기고 다음 실행에서 한 번만 제안한다")
	void learningFailureThenRetry() throws Exception {
		UUID id = observe("PREFERENCE", "재시도 규칙", null);
		useLearning(input -> { throw new IllegalStateException("모델 연결 실패"); });
		enableMemoryCuration();

		String failed = runMemoryCuration();
		assertThat(JsonPath.<String>read(failed, "$.learningStatus")).isEqualTo("FAILED");
		assertThat(JsonPath.<String>read(failed, "$.learningError")).isEqualTo("모델 연결 실패");
		assertThat(JsonPath.<String>read(failed, "$.status")).isEqualTo("FAILED");
		assertThat(experienceStatus(id)).isEqualTo("FAILED");
		assertThat(jdbc.sql("SELECT reason FROM memory.experience WHERE id = ?").param(id).query(String.class).single()).isNotBlank();
		assertThat(pending()).isEmpty();

		useLearning(NEW_RULE);
		String retried = runMemoryCuration();
		assertThat(JsonPath.<String>read(retried, "$.status")).isEqualTo("SUCCEEDED");
		assertThat(experienceStatus(id)).isEqualTo("DONE");
		assertThat(pending()).hasSize(1);
		runMemoryCuration();
		assertThat(pending()).hasSize(1);
	}

	@Test
	@DisplayName("RUNNING으로 남은 만료 실행은 정리되고 새 실행이 가능하다")
	void staleRunIsRecovered() throws Exception {
		UUID stale = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO curation.memory_run (id, trigger_type, timeout_seconds, status, started_at)
			VALUES (?, 'MANUAL', 10, 'RUNNING', now() - interval '1 hour')
			""").param(stale).update();
		useLearning(NEW_RULE);
		enableMemoryCuration();

		String fresh = runMemoryCuration();
		assertThat(JsonPath.<String>read(fresh, "$.status")).isEqualTo("SKIPPED");
		assertThat(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(stale).query(String.class).single()).isEqualTo("FAILED");
	}

	@Test
	@DisplayName("Inbox 실패와 Memory 실패는 서로의 실행 결과에 영향을 주지 않는다")
	void failuresAreIsolated() throws Exception {
		jdbc.sql("UPDATE curation.setting SET enabled = true, llm_model_id = ?").param(UUID.randomUUID()).update();
		when(inboxExecutor.open(any())).thenThrow(new IllegalStateException("inbox 모델 오류"));
		useLearning(NEW_RULE);
		enableMemoryCuration();

		observe("PREFERENCE", "Inbox 실패와 독립적으로 학습할 경험", null);
		UUID inbox = startInbox();
		assertThat(inboxStatus(inbox)).isEqualTo("FAILED");
		assertThat(JsonPath.<String>read(runMemoryCuration(), "$.status")).isEqualTo("SUCCEEDED");
		assertThat(inboxStatus(inbox)).isEqualTo("FAILED");

		jdbc.sql("UPDATE curation.run SET status = 'SUCCEEDED' WHERE id = ?").param(inbox).update();
		observe("PREFERENCE", "실패할 경험", null);
		useLearning(input -> { throw new IllegalStateException("메모리 모델 오류"); });
		assertThat(JsonPath.<String>read(runMemoryCuration(), "$.status")).isEqualTo("FAILED");
		assertThat(inboxStatus(inbox)).isEqualTo("SUCCEEDED");
	}

	private UUID startInbox() throws Exception {
		UUID id = UUID.fromString(JsonPath.read(json(adminPost("/api/admin/curation/runs", Map.of()).andExpect(status().isAccepted())), "$.id"));
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while ("RUNNING".equals(inboxStatus(id)) && System.nanoTime() < deadline) Thread.sleep(20);
		return id;
	}

	private String inboxStatus(UUID id) {
		return jdbc.sql("SELECT status FROM curation.run WHERE id = ?").param(id).query(String.class).single();
	}
}
