package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.TestcontainersConfiguration;

// 트랜잭션 경계를 검증하므로 롤백 래퍼 없이 실제로 커밋하고 직접 비운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("제안 승인의 동시성과 원자성")
class ProposalApprovalConcurrencyTests {

	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired MaintenanceService maintenance;
	@Autowired JdbcClient jdbc;
	@Autowired TransactionTemplate tx;

	@AfterEach
	void clean() {
		jdbc.sql("DROP TRIGGER IF EXISTS fail_approval ON memory.proposal").update();
		for (String table : List.of("evidence", "feedback", "revision", "proposal", "memory", "experience")) {
			jdbc.sql("DELETE FROM memory." + table).update();
		}
	}

	private MemoryDraft draft(String title) {
		return new MemoryDraft(title, title + " 내용", "GLOBAL", null);
	}

	private long count(String table) {
		return jdbc.sql("SELECT count(*) FROM memory." + table).query(Long.class).single();
	}

	@Test
	@DisplayName("같은 제안을 동시에 승인하면 하나만 성공한다")
	void concurrentApprovalSucceedsOnce() throws Exception {
		ProposalView p = proposals.propose(draft("규칙"), List.of(), false);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Object> approve = () -> {
				start.await();
				proposals.decide(p.id(), p.version(), "APPROVE");
				return null;
			};
			List<Future<Object>> results = List.of(pool.submit(approve), pool.submit(approve));
			start.countDown();

			int ok = 0;
			for (Future<Object> f : results) {
				try {
					f.get();
					ok++;
				} catch (ExecutionException e) {
					assertThat(e.getCause()).isInstanceOf(ConcurrentModificationException.class);
				}
			}
			assertThat(ok).isEqualTo(1);
		} finally {
			pool.shutdownNow();
		}
		assertThat(count("memory")).isEqualTo(1);
		assertThat(count("revision")).isEqualTo(1);
		assertThat(proposals.get(p.id()).status()).isEqualTo("APPROVED");
	}

	@Test
	@DisplayName("거절과 동시에 근거를 추가하면 거절된 제안에는 붙지 않는다")
	void evidenceCannotAttachAfterConcurrentRejection() throws Exception {
		UUID experience = memory.observe(new ExperienceView(null, "PREFERENCE", "작업", "근거", null, null, null, null));
		ProposalView proposal = proposals.propose(draft("규칙"), List.of(), false);
		CountDownLatch rejected = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<?> decision = pool.submit(() -> tx.executeWithoutResult(status -> {
				proposals.decide(proposal.id(), proposal.version(), "REJECT");
				rejected.countDown();
				try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
			}));
			rejected.await();
			Future<?> attachment = pool.submit(() -> proposals.attachEvidence(proposal.id(), List.of(experience)));
			release.countDown();
			decision.get();
			org.assertj.core.api.Assertions.assertThatThrownBy(attachment::get)
				.isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ConcurrentModificationException.class);
			assertThat(proposals.get(proposal.id()).evidence()).isEmpty();
		} finally {
			release.countDown();
			pool.shutdownNow();
		}
	}

	@Test
	@DisplayName("승인 도중 실패하면 기억·revision·제안이 모두 롤백된다")
	void failureDuringApprovalRollsBackEverything() {
		ProposalView p = proposals.propose(draft("규칙"), List.of(), false);
		jdbc.sql("""
			CREATE OR REPLACE FUNCTION memory.fail_approval() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'approval failed'; END $$ LANGUAGE plpgsql""").update();
		jdbc.sql("""
			CREATE TRIGGER fail_approval BEFORE UPDATE ON memory.proposal
			FOR EACH ROW WHEN (NEW.status = 'APPROVED') EXECUTE FUNCTION memory.fail_approval()""").update();

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.hasMessageContaining("approval failed");

		assertThat(count("memory")).isZero();
		assertThat(count("revision")).isZero();
		ProposalView after = proposals.get(p.id());
		assertThat(after.status()).isEqualTo("PENDING");
		assertThat(after.memoryId()).isNull();
	}

	@Test
	@DisplayName("기존 기억의 승인 도중 실패해도 기억 version과 revision이 그대로다")
	void failureDuringMaintenanceRollsBack() {
		proposals.proposeAndApprove(draft("규칙"), List.of());
		MemoryView a = memory.list().get(0);
		ProposalView p = maintenance.create(new MaintenanceRequest("SUSPEND", "ADMIN", "정리",
			List.of(new SourceRef(a.id(), a.version())), List.of(), List.of()));
		jdbc.sql("""
			CREATE OR REPLACE FUNCTION memory.fail_approval() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'approval failed'; END $$ LANGUAGE plpgsql""").update();
		jdbc.sql("""
			CREATE TRIGGER fail_approval BEFORE UPDATE ON memory.proposal
			FOR EACH ROW WHEN (NEW.status = 'APPROVED') EXECUTE FUNCTION memory.fail_approval()""").update();

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.hasMessageContaining("approval failed");

		assertThat(memory.list().get(0)).isEqualTo(a);
		assertThat(count("revision")).isEqualTo(1);
		assertThat(proposals.get(p.id()).status()).isEqualTo("PENDING");
	}
}
