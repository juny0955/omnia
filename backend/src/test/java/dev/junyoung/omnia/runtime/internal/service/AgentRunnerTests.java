package dev.junyoung.omnia.runtime.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.runtime.internal.agent.AgentExecution;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgent;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.internal.model.ItemOutcome;
import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.RunResult;
import dev.junyoung.omnia.runtime.internal.model.RunStatus;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;

// 겹침 검사는 여러 스레드가 필요하므로 트랜잭션 없이 실행하고 만든 행은 직접 지운다.
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.ALL_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, AgentRunnerTests.FakeAgentConfig.class})
@DisplayName("내부 에이전트 실행 진입점")
class AgentRunnerTests {

	static class FakeAgent implements InternalAgent {

		interface Behavior {
			void run(AgentExecution execution) throws Exception;
		}

		volatile Behavior behavior = execution -> {
		};

		@Override
		public String kind() {
			return "FAKE";
		}

		@Override
		public Permission requiredPermission() {
			return Permission.CURATION_PROCESS;
		}

		@Override
		public boolean execute(AgentExecution execution) throws Exception {
			behavior.run(execution);
			return true;
		}
	}

	@TestConfiguration
	static class FakeAgentConfig {

		@Bean
		FakeAgent fakeAgent() {
			return new FakeAgent();
		}
	}

	@Autowired
	AgentRunner runner;

	@Autowired
	FakeAgent fake;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	AgentDirectory agents;

	@MockitoBean
	LlmModels llmModels;

	private final List<UUID> profileIds = new ArrayList<>();
	private final UUID modelId = UUID.randomUUID();

	@AfterEach
	void cleanUp() {
		for (UUID id : profileIds) {
			jdbc.sql("DELETE FROM runtime.run WHERE profile_id = ?").param(id).update();
			jdbc.sql("DELETE FROM runtime.profile WHERE id = ?").param(id).update();
		}
	}

	private UUID profile(UUID agentId, String kind, boolean enabled) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO runtime.profile (id, agent_id, name, kind, llm_model_id, prompt_asset_id, max_items_per_run,
			                             item_timeout_seconds, enabled)
			VALUES (?, ?, ?, ?, ?, ?, 10, 60, ?)
			""")
			.params(id, agentId, "p-" + id, kind, modelId, UUID.randomUUID(), enabled)
			.update();
		profileIds.add(id);
		return id;
	}

	private UUID readyProfile() {
		UUID agentId = UUID.randomUUID();
		allow(agentId, AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));
		when(llmModels.chatClient(modelId)).thenReturn(mock(ChatClient.class));
		when(llmModels.modelIdentifier(modelId)).thenReturn("deepseek-test");
		return profile(agentId, "FAKE", true);
	}

	private void allow(UUID agentId, AgentType type, AgentStatus status, Set<Permission> permissions) {
		when(agents.find(agentId)).thenReturn(Optional.of(new AgentProfile(agentId, "a", type, status, permissions)));
	}

	private Map<String, Object> run(UUID id) {
		return jdbc.sql("SELECT * FROM runtime.run WHERE id = ?").param(id).query().singleRow();
	}

	private void assertSkipped(RunResult result, String messagePart) {
		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED);
		Map<String, Object> row = run(result.runId());
		assertThat(row.get("status")).isEqualTo("SKIPPED");
		assertThat((String) row.get("error_message")).contains(messagePart);
		assertThat(row.get("finished_at")).isNotNull();
	}

	@Test
	@DisplayName("실행에 성공하면 SUCCEEDED로 기록하고 항목과 트리거를 남긴다")
	void succeeds() {
		UUID profileId = readyProfile();
		UUID triggerId = UUID.randomUUID();
		UUID subject = UUID.randomUUID();
		fake.behavior = execution -> {
			assertThat(execution.chatClient()).isNotNull();
			execution.recordItem(new ItemRecord("INBOX_ITEM", subject, ItemOutcome.SUCCEEDED, "PROMOTED", null,
				Instant.now(), Instant.now(), 10, 5));
		};

		RunResult result = runner.run(profileId, triggerId, TriggerType.SCHEDULE);

		assertThat(result.status()).isEqualTo(RunStatus.SUCCEEDED);
		Map<String, Object> row = run(result.runId());
		assertThat(row.get("status")).isEqualTo("SUCCEEDED");
		assertThat(row.get("trigger_id")).isEqualTo(triggerId);
		assertThat(row.get("trigger_type")).isEqualTo("SCHEDULE");
		assertThat(row.get("kind")).isEqualTo("FAKE");
		assertThat(row.get("llm_model_id")).isEqualTo(modelId);
		assertThat(row.get("model")).isEqualTo("deepseek-test");
		assertThat(jdbc.sql("SELECT count(*) FROM runtime.run_item WHERE run_id = ? AND subject_id = ?")
			.params(result.runId(), subject).query(Long.class).single()).isEqualTo(1L);
	}

	@Test
	@DisplayName("에이전트가 예외를 던지면 FAILED로 기록한다")
	void failsWhenAgentThrows() {
		UUID profileId = readyProfile();
		fake.behavior = execution -> {
			throw new IllegalStateException("LLM 호출 실패");
		};

		RunResult result = runner.run(profileId, null, TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.FAILED);
		assertThat(run(result.runId()).get("error_message")).isEqualTo("LLM 호출 실패");
	}

	@Test
	@DisplayName("모델을 쓸 수 없으면 FAILED로 기록하고 에이전트를 실행하지 않는다")
	void failsWhenModelUnavailable() {
		UUID profileId = readyProfile();
		when(llmModels.chatClient(any())).thenThrow(new IllegalStateException("모델 비활성"));
		var called = new boolean[1];
		fake.behavior = execution -> called[0] = true;

		RunResult result = runner.run(profileId, null, TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.FAILED);
		assertThat(called[0]).isFalse();
	}

	@Test
	@DisplayName("프로필이 비활성이면 건너뛴다")
	void skipsDisabledProfile() {
		UUID agentId = UUID.randomUUID();
		allow(agentId, AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));

		RunResult result = runner.run(profile(agentId, "FAKE", false), null, TriggerType.MANUAL);

		assertSkipped(result, "비활성 프로필");
	}

	@Test
	@DisplayName("지원하지 않는 종류면 건너뛴다")
	void skipsUnknownKind() {
		UUID agentId = UUID.randomUUID();
		allow(agentId, AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));

		RunResult result = runner.run(profile(agentId, "UNKNOWN", true), null, TriggerType.MANUAL);

		assertSkipped(result, "지원하지 않는 종류");
	}

	@Test
	@DisplayName("에이전트가 없거나 내부 에이전트가 아니거나 비활성이면 건너뛴다")
	void skipsInvalidAgent() {
		UUID missing = UUID.randomUUID();
		when(agents.find(missing)).thenReturn(Optional.empty());
		assertSkipped(runner.run(profile(missing, "FAKE", true), null, TriggerType.MANUAL), "찾을 수 없습니다");

		UUID external = UUID.randomUUID();
		allow(external, AgentType.EXTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));
		assertSkipped(runner.run(profile(external, "FAKE", true), null, TriggerType.MANUAL), "내부 에이전트가 아닙니다");

		UUID disabled = UUID.randomUUID();
		allow(disabled, AgentType.INTERNAL, AgentStatus.DISABLED, Set.of(Permission.CURATION_PROCESS));
		assertSkipped(runner.run(profile(disabled, "FAKE", true), null, TriggerType.MANUAL), "비활성 에이전트");
	}

	@Test
	@DisplayName("종류에 필요한 권한이 없으면 건너뛴다")
	void skipsWithoutPermission() {
		UUID agentId = UUID.randomUUID();
		allow(agentId, AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of(Permission.KNOWLEDGE_READ));

		RunResult result = runner.run(profile(agentId, "FAKE", true), null, TriggerType.MANUAL);

		assertSkipped(result, "curation:process");
	}

	@Test
	@DisplayName("건너뛴 실행에서는 모델 클라이언트도 만들지 않는다")
	void skippedRunDoesNotTouchModel() {
		UUID agentId = UUID.randomUUID();
		allow(agentId, AgentType.INTERNAL, AgentStatus.DISABLED, Set.of(Permission.CURATION_PROCESS));

		runner.run(profile(agentId, "FAKE", true), null, TriggerType.MANUAL);

		org.mockito.Mockito.verifyNoInteractions(llmModels);
	}

	@Test
	@DisplayName("같은 프로필도 실행 중에 다시 실행할 수 있다")
	void sameProfileRunsConcurrently() throws Exception {
		UUID profileId = readyProfile();
		var started = new CountDownLatch(1);
		var release = new CountDownLatch(1);
		fake.behavior = execution -> {
			started.countDown();
			release.await(10, TimeUnit.SECONDS);
		};
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<RunResult> first = executor.submit(() -> runner.run(profileId, null, TriggerType.SCHEDULE));
			assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
			fake.behavior = execution -> {
			};

			RunResult second = runner.run(profileId, null, TriggerType.MANUAL);

			assertThat(second.status()).isEqualTo(RunStatus.SUCCEEDED);
			assertThat(run(second.runId()).get("status")).isEqualTo("SUCCEEDED");
			release.countDown();
			RunResult firstResult = first.get(10, TimeUnit.SECONDS);
			assertThat(firstResult.status()).isEqualTo(RunStatus.SUCCEEDED);
			assertThat(firstResult.runId()).isNotEqualTo(second.runId());
		} finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName("없는 프로필은 예외이고 이력을 남기지 않는다")
	void unknownProfile() {
		UUID id = UUID.randomUUID();

		assertThatThrownBy(() -> runner.run(id, null, TriggerType.MANUAL))
			.isInstanceOf(ProfileNotFoundException.class);
		assertThat(jdbc.sql("SELECT count(*) FROM runtime.run WHERE profile_id = ?").param(id).query(Long.class)
			.single()).isZero();
	}
}
