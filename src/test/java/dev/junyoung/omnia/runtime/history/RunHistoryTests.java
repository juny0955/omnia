package dev.junyoung.omnia.runtime.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("실행 이력 조회")
class RunHistoryTests {

	@Autowired
	RunHistory history;

	@Autowired
	JdbcClient jdbc;

	private UUID run(UUID agentId, UUID profileId, String status, String startedAt) {
		UUID id = UUID.randomUUID();
		boolean running = status.equals("RUNNING");
		jdbc.sql("""
			INSERT INTO runtime.run (id, agent_id, profile_id, kind, trigger_type, status, started_at, finished_at)
			VALUES (?, ?, ?, 'CURATOR', 'MANUAL', ?, ?::timestamptz, ?::timestamptz + interval '1 minute' * ?)
			""")
			.params(id, agentId, profileId, status, startedAt, startedAt, running ? null : 1)
			.update();
		return id;
	}

	private void item(UUID runId, String outcome, Integer in, Integer out) {
		jdbc.sql("""
			INSERT INTO runtime.run_item (run_id, subject_type, subject_id, outcome, started_at, finished_at,
			                              input_tokens, output_tokens)
			VALUES (?, 'INBOX_ITEM', ?, ?, now(), now(), ?, ?)
			""")
			.params(runId, UUID.randomUUID(), outcome, in, out)
			.update();
	}

	@Test
	@DisplayName("조건으로 거르고 최신 실행부터 돌려준다")
	void filtersAndOrders() {
		UUID agent = UUID.randomUUID();
		UUID p1 = UUID.randomUUID();
		UUID p2 = UUID.randomUUID();
		UUID old = run(agent, p1, "SUCCEEDED", "2026-12-01T00:00:00Z");
		UUID recent = run(agent, p1, "FAILED", "2026-12-02T00:00:00Z");
		UUID otherProfile = run(agent, p2, "SUCCEEDED", "2026-12-03T00:00:00Z");
		run(UUID.randomUUID(), UUID.randomUUID(), "SUCCEEDED", "2026-12-04T00:00:00Z");

		assertThat(history.list(new RunQuery(agent, null, null, null, null))).extracting(RunSummary::id)
			.containsExactly(otherProfile, recent, old);
		assertThat(history.list(new RunQuery(agent, p1, null, null, null))).extracting(RunSummary::id)
			.containsExactly(recent, old);
		assertThat(history.list(new RunQuery(agent, null, "failed", null, null))).extracting(RunSummary::id)
			.containsExactly(recent);
	}

	@Test
	@DisplayName("limit과 offset으로 나눠서 조회한다")
	void paginates() {
		UUID agent = UUID.randomUUID();
		UUID profile = UUID.randomUUID();
		UUID first = run(agent, profile, "SUCCEEDED", "2026-12-01T00:00:00Z");
		UUID second = run(agent, profile, "SUCCEEDED", "2026-12-02T00:00:00Z");
		UUID third = run(agent, profile, "SUCCEEDED", "2026-12-03T00:00:00Z");

		assertThat(history.list(new RunQuery(agent, null, null, 2, 0))).extracting(RunSummary::id)
			.containsExactly(third, second);
		assertThat(history.list(new RunQuery(agent, null, null, 2, 2))).extracting(RunSummary::id)
			.containsExactly(first);
	}

	@Test
	@DisplayName("상세에는 항목과 집계(성공·실패 건수, 토큰)가 들어간다")
	void detailWithItems() {
		UUID run = run(UUID.randomUUID(), UUID.randomUUID(), "SUCCEEDED", "2026-12-01T00:00:00Z");
		item(run, "SUCCEEDED", 100, 20);
		item(run, "SUCCEEDED", 50, 10);
		item(run, "FAILED", null, null);

		RunDetail detail = history.get(run);

		assertThat(detail.items()).hasSize(3);
		assertThat(detail.run().succeededItems()).isEqualTo(2);
		assertThat(detail.run().failedItems()).isEqualTo(1);
		assertThat(detail.run().inputTokens()).isEqualTo(150);
		assertThat(detail.run().outputTokens()).isEqualTo(30);
		assertThat(history.list(new RunQuery(null, null, null, 200, 0)))
			.filteredOn(r -> r.id().equals(run)).singleElement()
			.satisfies(r -> assertThat(r.succeededItems()).isEqualTo(2));
	}

	@Test
	@DisplayName("항목이 없는 실행은 집계가 0이다")
	void emptyRunHasZeroTotals() {
		UUID run = run(UUID.randomUUID(), UUID.randomUUID(), "SKIPPED", "2026-12-01T00:00:00Z");

		RunSummary summary = history.get(run).run();

		assertThat(summary.succeededItems()).isZero();
		assertThat(summary.inputTokens()).isZero();
	}

	@Test
	@DisplayName("없는 실행과 잘못된 조건은 거부한다")
	void rejectsInvalid() {
		assertThatThrownBy(() -> history.get(UUID.randomUUID())).isInstanceOf(RunNotFoundException.class);
		assertThatThrownBy(() -> new RunQuery(null, null, "UNKNOWN", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RunQuery(null, null, null, 0, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RunQuery(null, null, null, 201, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RunQuery(null, null, null, null, -1))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
