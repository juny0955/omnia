package dev.junyoung.omnia.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.runtime.history.RunDetail;
import dev.junyoung.omnia.runtime.history.RunHistory;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgents;
import dev.junyoung.omnia.runtime.internal.model.RunResult;
import dev.junyoung.omnia.runtime.internal.model.RunStatus;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;
import dev.junyoung.omnia.runtime.internal.service.AgentRunner;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("내장 구현이 없는 런타임")
class RuntimeWithoutImplementationTests {

	@Autowired
	InternalAgents implementations;

	@Autowired
	AgentRunner runner;

	@Autowired
	RunHistory history;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("구현이 하나도 없어도 앱이 뜨고 지원하는 종류가 없다")
	void startsWithoutImplementations() {
		assertThat(implementations.kinds()).isEmpty();
	}

	@Test
	@DisplayName("예전 CURATOR 프로필은 지원하지 않는 종류로 건너뛰고 이력에 사유를 남긴다")
	void legacyCuratorProfileIsSkipped() {
		UUID profileId = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO runtime.profile (id, agent_id, name, kind, llm_model_id, prompt_asset_id, max_items_per_run,
			                             item_timeout_seconds, enabled)
			VALUES (?, ?, 'legacy', 'CURATOR', ?, ?, 10, 60, true)
			""")
			.params(profileId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).update();

		RunResult result = runner.run(profileId, null, TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED);
		RunDetail detail = history.get(result.runId());
		assertThat(detail.run().status()).isEqualTo("SKIPPED");
		assertThat(detail.run().errorMessage()).contains("지원하지 않는 종류").contains("CURATOR");
		assertThat(detail.items()).isEmpty();
	}
}
